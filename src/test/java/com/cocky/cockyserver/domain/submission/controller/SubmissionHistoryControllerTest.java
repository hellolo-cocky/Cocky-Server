package com.cocky.cockyserver.domain.submission.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.global.security.jwt.JwtProvider;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * GET /api/v1/submissions/me, /me/{id} — 보안 필터·서비스·GlobalExceptionHandler를 실제로 올린 통합 슬라이스.
 * 테스트 메서드 단위로 롤백되므로 데이터는 각 테스트가 직접 만든다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SubmissionHistoryControllerTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 7, 6, 0, 0);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtProvider jwtProvider;

    @Autowired
    private EntityManager entityManager;

    private User me;
    private User other;
    private Problem problem;
    private String bearer;

    @BeforeEach
    void setUp() {
        me = persistUser(1001L, "me@gsm.hs.kr");
        other = persistUser(1002L, "other@gsm.hs.kr");
        Topic topic = new Topic("구현", 1);
        entityManager.persist(topic);
        Round round = new Round(topic, LocalDate.of(2026, 7, 6), BASE, BASE.plusDays(1));
        entityManager.persist(round);
        problem = new Problem(round, "두 수의 합", "내용", Language.JAVA, Difficulty.EASY, false);
        entityManager.persist(problem);
        bearer = "Bearer " + jwtProvider.generateAccessToken(me.getId(), Role.STUDENT);
    }

    private User persistUser(Long datagsmId, String email) {
        User user = new User(datagsmId, email, "학생", 2, 3, 1, "SW과", Role.STUDENT);
        entityManager.persist(user);
        return user;
    }

    private Submission persistSubmission(User owner, Verdict verdict, int hoursAfterBase) {
        Submission submission = new Submission(owner, problem, Language.JAVA, "print(1)", false);
        submission.updateResult(verdict, new BigDecimal("10.00"));
        ReflectionTestUtils.setField(submission, "submittedAt", BASE.plusHours(hoursAfterBase));
        entityManager.persist(submission);
        return submission;
    }

    @Test
    void 내_목록은_본인_제출만_최신순으로_내려준다() throws Exception {
        persistSubmission(me, Verdict.WA, 1);
        persistSubmission(me, Verdict.PENDING, 2);
        persistSubmission(other, Verdict.AC, 3);

        mockMvc.perform(get("/api/v1/submissions/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].verdict").value("PENDING"))
                .andExpect(jsonPath("$.content[1].verdict").value("WA"))
                .andExpect(jsonPath("$.content[0].problemTitle").value("두 수의 합"))
                .andExpect(jsonPath("$.content[0].difficulty").value("EASY"))
                .andExpect(jsonPath("$.content[0].language").value("JAVA"))
                .andExpect(jsonPath("$.content[0].aiScore").doesNotExist());
    }

    @Test
    void 페이징_파라미터대로_잘라서_내려준다() throws Exception {
        for (int i = 1; i <= 5; i++) {
            persistSubmission(me, Verdict.AC, i);
        }

        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("page", "1").param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.number").value(1));
    }

    @Test
    void 클라이언트가_보낸_sort는_무시하고_최신순을_유지한다() throws Exception {
        persistSubmission(me, Verdict.WA, 1);
        persistSubmission(me, Verdict.AC, 2);

        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("sort", "verdict,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].verdict").value("AC"));
    }

    // ── 필터(from/to/problemId) ─────────────────────────────────────────────────────
    // BASE = 2026-07-06T00:00 KST. submitted_at은 KST 벽시계 시각으로 저장된다.

    private Problem persistProblem(String title) {
        Problem another = new Problem(problem.getRound(), title, "내용", Language.JAVA, Difficulty.HARD, false);
        entityManager.persist(another);
        return another;
    }

    private Submission persistSubmission(User owner, Problem target, Verdict verdict, int hoursAfterBase) {
        Submission submission = new Submission(owner, target, Language.JAVA, "print(1)", false);
        submission.updateResult(verdict, new BigDecimal("10.00"));
        ReflectionTestUtils.setField(submission, "submittedAt", BASE.plusHours(hoursAfterBase));
        entityManager.persist(submission);
        return submission;
    }

    @Test
    void 기간은_from을_포함하고_to는_포함하지_않는다() throws Exception {
        persistSubmission(me, Verdict.WA, 0);   // from 이전
        persistSubmission(me, Verdict.RE, 1);   // == from → 포함
        persistSubmission(me, Verdict.TLE, 2);
        persistSubmission(me, Verdict.AC, 3);   // == to → 제외

        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("from", "2026-07-06T01:00:00+09:00")
                        .param("to", "2026-07-06T03:00:00+09:00")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].verdict").value("TLE"))
                .andExpect(jsonPath("$.content[1].verdict").value("RE"));
    }

    @Test
    void 오프셋이_달라도_같은_순간으로_비교한다() throws Exception {
        persistSubmission(me, Verdict.WA, 1);
        persistSubmission(me, Verdict.AC, 2);

        // 2026-07-05T17:00Z == 2026-07-06T02:00+09:00
        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("from", "2026-07-05T17:00:00Z")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].verdict").value("AC"));
    }

    @Test
    void problemId만_주면_해당_문제의_본인_제출만_내려준다() throws Exception {
        Problem hard = persistProblem("최단 경로");
        persistSubmission(me, problem, Verdict.WA, 1);
        persistSubmission(me, hard, Verdict.TLE, 2);
        persistSubmission(me, hard, Verdict.AC, 3);
        persistSubmission(other, hard, Verdict.AC, 4);

        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("problemId", String.valueOf(hard.getId()))
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].verdict").value("AC"))
                .andExpect(jsonPath("$.content[1].verdict").value("TLE"))
                .andExpect(jsonPath("$.content[0].problemTitle").value("최단 경로"));
    }

    @Test
    void 기간과_problemId를_함께_주면_두_조건을_모두_만족하는_제출만_내려준다() throws Exception {
        Problem hard = persistProblem("최단 경로");
        persistSubmission(me, hard, Verdict.WA, 1);       // 기간 밖
        persistSubmission(me, hard, Verdict.TLE, 2);      // 매칭
        persistSubmission(me, problem, Verdict.AC, 2);    // 다른 문제
        persistSubmission(me, hard, Verdict.AC, 5);       // 기간 밖(to 이후)

        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("from", "2026-07-06T02:00:00+09:00")
                        .param("to", "2026-07-06T05:00:00+09:00")
                        .param("problemId", String.valueOf(hard.getId()))
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].verdict").value("TLE"));
    }

    @Test
    void from이_to와_같거나_늦으면_400이다() throws Exception {
        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("from", "2026-07-06T03:00:00+09:00")
                        .param("to", "2026-07-06T03:00:00+09:00")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));

        // 오프셋이 달라도 순간 기준: 2026-07-05T19:00Z == 04:00 KST > 03:00 KST
        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("from", "2026-07-05T19:00:00Z")
                        .param("to", "2026-07-06T03:00:00+09:00")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
    }

    @Test
    void 날짜_형식이_잘못되면_400이다() throws Exception {
        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("from", "2026/07/06")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 필터를_걸어도_submittedAt_역순_동시각이면_id_역순이고_sort는_무시한다() throws Exception {
        Submission first = persistSubmission(me, Verdict.WA, 2);
        Submission second = persistSubmission(me, Verdict.TLE, 2);   // first와 동시각, id가 더 큼
        Submission latest = persistSubmission(me, Verdict.AC, 3);
        persistSubmission(me, Verdict.RE, 1);

        mockMvc.perform(get("/api/v1/submissions/me")
                        .param("from", "2026-07-06T02:00:00+09:00")
                        .param("problemId", String.valueOf(problem.getId()))
                        .param("sort", "submittedAt,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].submissionId").value(latest.getId()))
                .andExpect(jsonPath("$.content[1].submissionId").value(second.getId()))
                .andExpect(jsonPath("$.content[2].submissionId").value(first.getId()));
    }

    @Test
    void 본인_제출_상세는_코드와_문제_정보를_내려준다() throws Exception {
        Submission mine = persistSubmission(me, Verdict.AC, 1);
        mine.applyFeedback(new BigDecimal("3.00"), new BigDecimal("2.00"), new BigDecimal("1.00"), "깔끔해요");

        mockMvc.perform(get("/api/v1/submissions/me/{id}", mine.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId").value(mine.getId()))
                .andExpect(jsonPath("$.problemTitle").value("두 수의 합"))
                .andExpect(jsonPath("$.code").value("print(1)"))
                .andExpect(jsonPath("$.aiScore").value(6.0))
                .andExpect(jsonPath("$.comment").value("깔끔해요"));
    }

    @Test
    void 타인_제출_상세는_403이_아니라_404다() throws Exception {
        Submission others = persistSubmission(other, Verdict.AC, 1);

        mockMvc.perform(get("/api/v1/submissions/me/{id}", others.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBMISSION_NOT_FOUND"));
    }

    @Test
    void 없는_제출과_타인_제출은_같은_응답이다() throws Exception {
        Submission others = persistSubmission(other, Verdict.AC, 1);
        long missingId = others.getId() + 1000;

        String existingBody = mockMvc.perform(get("/api/v1/submissions/me/{id}", others.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andReturn().getResponse().getContentAsString();
        String missingBody = mockMvc.perform(get("/api/v1/submissions/me/{id}", missingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andReturn().getResponse().getContentAsString();

        // 메시지에 id가 들어가므로 id만 맞춰 비교한다 — 상태·code·문구가 같아야 존재 여부를 알 수 없다.
        org.assertj.core.api.Assertions.assertThat(existingBody.replace(String.valueOf(others.getId()), "ID"))
                .isEqualTo(missingBody.replace(String.valueOf(missingId), "ID"));
    }

    @Test
    void feedback도_타인_제출이면_404다() throws Exception {
        Submission others = persistSubmission(other, Verdict.AC, 1);

        mockMvc.perform(get("/api/v1/submissions/{id}/feedback", others.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBMISSION_NOT_FOUND"));
    }

    @Test
    void 본인_제출이어도_옛_경로_submissions_id는_더_이상_없다() throws Exception {
        Submission mine = persistSubmission(me, Verdict.AC, 1);

        // 상세는 /me/{id}로 일원화 — 옛 경로는 본인 제출이어도 200이 나오면 안 된다.
        mockMvc.perform(get("/api/v1/submissions/{id}", mine.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void 토큰이_없으면_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/submissions/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/submissions/me/best-scores")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/submissions/me/wrong-notes")).andExpect(status().isUnauthorized());
    }

    // ── 난이도별 최고 점수 / 오답 노트 ─────────────────────────────────────────────

    @Test
    void 최고점수는_항상_3개_난이도를_순서대로_내려주고_없으면_null이다() throws Exception {
        persistSubmission(me, Verdict.AC, 1);                      // EASY 10.00
        persistSubmission(other, persistProblem("최단 경로"), Verdict.AC, 2);   // 타인의 HARD

        mockMvc.perform(get("/api/v1/submissions/me/best-scores").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].difficulty").value("EASY"))
                .andExpect(jsonPath("$[0].bestScore").value(10.0))
                .andExpect(jsonPath("$[0].maxScore").value(60.0))
                .andExpect(jsonPath("$[0].solvedCount").value(1))
                .andExpect(jsonPath("$[1].difficulty").value("NORMAL"))
                .andExpect(jsonPath("$[1].bestScore").value(nullValue()))
                .andExpect(jsonPath("$[1].maxScore").value(80.0))
                .andExpect(jsonPath("$[1].solvedCount").value(0))
                .andExpect(jsonPath("$[2].difficulty").value("HARD"))
                .andExpect(jsonPath("$[2].bestScore").value(nullValue()))
                .andExpect(jsonPath("$[2].maxScore").value(100.0))
                .andExpect(jsonPath("$[2].solvedCount").value(0));
    }

    @Test
    void 오답노트는_Page_형태로_내려주고_solved로_거른다() throws Exception {
        Submission wrong = persistSubmission(me, Verdict.WA, 1);

        mockMvc.perform(get("/api/v1/submissions/me/wrong-notes").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].problemId").value(problem.getId()))
                .andExpect(jsonPath("$.content[0].problemTitle").value("두 수의 합"))
                .andExpect(jsonPath("$.content[0].difficulty").value("EASY"))
                .andExpect(jsonPath("$.content[0].lastVerdict").value("WA"))
                .andExpect(jsonPath("$.content[0].lastSubmissionId").value(wrong.getId()))
                .andExpect(jsonPath("$.content[0].lastSubmittedAt").value("2026-07-06T01:00:00"))
                .andExpect(jsonPath("$.content[0].solved").value(false));

        mockMvc.perform(get("/api/v1/submissions/me/wrong-notes")
                        .param("solved", "true")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void 오답노트는_size를_100으로_제한하고_sort를_무시한다() throws Exception {
        persistSubmission(me, Verdict.WA, 1);

        mockMvc.perform(get("/api/v1/submissions/me/wrong-notes")
                        .param("size", "500").param("sort", "nope,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void 일본어로_요청하면_번역한_제목을_주고_번역이_없으면_한국어를_준다() throws Exception {
        Submission submission = persistSubmission(me, Verdict.WA, 1);
        for (String path : new String[] {"/me", "/me/wrong-notes"}) {
            mockMvc.perform(get("/api/v1/submissions" + path).header(HttpHeaders.AUTHORIZATION, bearer)
                            .header(HttpHeaders.ACCEPT_LANGUAGE, "ja"))
                    .andExpect(jsonPath("$.content[0].problemTitle").value("두 수의 합"));
        }

        problem.applyJapanese("2つの数の和", "内容です");
        entityManager.flush();

        for (String path : new String[] {"/me", "/me/wrong-notes"}) {
            mockMvc.perform(get("/api/v1/submissions" + path).header(HttpHeaders.AUTHORIZATION, bearer)
                            .header(HttpHeaders.ACCEPT_LANGUAGE, "ja"))
                    .andExpect(jsonPath("$.content[0].problemTitle").value("2つの数の和"));
            mockMvc.perform(get("/api/v1/submissions" + path).header(HttpHeaders.AUTHORIZATION, bearer)
                            .header(HttpHeaders.ACCEPT_LANGUAGE, "ko"))
                    .andExpect(jsonPath("$.content[0].problemTitle").value("두 수의 합"));
        }
        mockMvc.perform(get("/api/v1/submissions/me/" + submission.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer).header(HttpHeaders.ACCEPT_LANGUAGE, "ja"))
                .andExpect(jsonPath("$.problemTitle").value("2つの数の和"));
        mockMvc.perform(get("/api/v1/problems/" + problem.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer).header(HttpHeaders.ACCEPT_LANGUAGE, "ja"))
                .andExpect(jsonPath("$.title").value("2つの数の和"))
                .andExpect(jsonPath("$.content").value("内容です"));
        mockMvc.perform(get("/api/v1/problems").param("keyword", "2つの")
                        .header(HttpHeaders.AUTHORIZATION, bearer).header(HttpHeaders.ACCEPT_LANGUAGE, "ja"))
                .andExpect(jsonPath("$.content[0].title").value("2つの数の和"));
    }

    @Test
    void 피드백은_일본어로_처음_볼_때_번역해_저장한다() throws Exception {
        Submission submission = persistSubmission(me, Verdict.AC, 1);
        submission.applyFeedback(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, "잘했어요");
        entityManager.flush();

        mockMvc.perform(get("/api/v1/submissions/" + submission.getId() + "/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer).header(HttpHeaders.ACCEPT_LANGUAGE, "ja"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comment").value("(デモ) 잘했어요"));

        entityManager.refresh(submission);
        assertThat(submission.getFeedbackCommentJa()).isEqualTo("(デモ) 잘했어요");
        assertThat(submission.getFeedbackComment()).isEqualTo("잘했어요");
    }
}
