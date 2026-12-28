package com.cocky.cockyserver.domain.submission.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.global.config.JpaAuditingConfig;
import com.cocky.cockyserver.global.i18n.ContentLang;
import com.cocky.cockyserver.domain.submission.dto.SubmissionSummaryResponse;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.assertj.core.groups.Tuple;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PeriodStats 집계 쿼리(languageCounts/difficultyCounts/wrongTypeCounts) 정확성 검증 +
 * 내 풀이 기록 조회(목록 프로젝션/상세 fetch join) 검증.
 * submittedAt은 엔티티 생성자가 {@code LocalDateTime.now()}를 직접 찍어버려 원하는 시각을
 * 주입할 수 없으므로, persist 이후 리플렉션으로 덮어써 기간 경계 케이스를 재현한다
 * (ProblemRepositoryTest의 id 리플렉션 세팅과 같은 이유).
 */
// User의 createdAt/updatedAt은 JPA Auditing(@CreatedDate)이 채운다 — @DataJpaTest 슬라이스는
// 기본적으로 JpaAuditingConfig를 스캔하지 않으므로 명시적으로 가져와야 NOT NULL 제약을 만족한다.
// generate_statistics: 풀이 기록 목록이 N+1 없이 고정된 쿼리 수로 나가는지(prepareStatementCount) 확인하려고 켠다.
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Import({JpaAuditingConfig.class, com.cocky.cockyserver.global.config.ClockConfig.class})
class SubmissionRepositoryTest {

    private static final LocalDateTime PERIOD_START = LocalDateTime.of(2026, 7, 6, 0, 0);
    private static final LocalDateTime PERIOD_END = LocalDateTime.of(2026, 7, 12, 0, 0);

    @Autowired
    private SubmissionRepository submissionRepository;

    @Autowired
    private EntityManager entityManager;

    private User persistUser() {
        return persistUser(1001L, "student@gsm.hs.kr");
    }

    private User persistUser(Long datagsmId, String email) {
        User user = new User(datagsmId, email, "학생", 2, 3, 1, "SW과", Role.STUDENT);
        entityManager.persist(user);
        return user;
    }

    /** topic.topic_order는 유니크라 헬퍼가 주제를 만들 때마다 순번을 올린다. */
    private int topicSeq = 0;

    private Problem persistProblem(Language language, Difficulty difficulty) {
        return persistProblem(language, difficulty, "제목");
    }

    private Problem persistProblem(Language language, Difficulty difficulty, String title) {
        Topic topic = new Topic("구현", ++topicSeq);
        entityManager.persist(topic);
        Round round = new Round(topic, LocalDate.of(2026, 7, 6),
                PERIOD_START, PERIOD_END);
        entityManager.persist(round);
        Problem problem = new Problem(round, title, "내용", language, difficulty, false);
        entityManager.persist(problem);
        return problem;
    }

    /**
     * submittedAt을 임의 시각으로 고정한 제출을 만들어 저장한다. id 생성 전략이 IDENTITY라
     * persist() 시점에 즉시 INSERT가 나가므로, 리플렉션으로 필드를 덮어쓰는 건 반드시
     * persist() 호출 "전"에 해야 한다 — 이후에 덮어쓰면 이미 나간 INSERT에는 반영되지 않는다.
     */
    private Submission persistSubmission(User user, Problem problem, Language language, Verdict verdict,
                                          LocalDateTime submittedAt) {
        Submission submission = new Submission(user, problem, language, "print(1)", false);
        submission.updateResult(verdict, BigDecimal.ZERO.setScale(2));
        ReflectionTestUtils.setField(submission, "submittedAt", submittedAt);
        entityManager.persist(submission);
        return submission;
    }

    @Test
    void 날짜별_제출_수를_PENDING을_빼고_from_이후만_센다() {
        User user = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);
        persistSubmission(user, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(1));
        persistSubmission(user, problem, Language.JAVA, Verdict.WA, PERIOD_START.plusHours(5));
        persistSubmission(user, problem, Language.JAVA, Verdict.PENDING, PERIOD_START.plusHours(6));
        persistSubmission(user, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusDays(1).plusHours(1));
        persistSubmission(user, problem, Language.JAVA, Verdict.AC, PERIOD_START.minusDays(1));
        entityManager.flush();

        var rows = submissionRepository.aggregateDailySubmissionCounts(user.getId(), PERIOD_START);

        assertThat(rows).extracting(r -> r.getDay().toString(), r -> r.getCount())
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("2026-07-06", 2L),
                        org.assertj.core.groups.Tuple.tuple("2026-07-07", 1L));
    }

    @Test
    void 언어와_난이도는_AC로_푼_문제를_중복없이_세고_오답유형은_제출_기준으로_센다() {
        User user = persistUser();
        Problem easyJava = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem normalPython = persistProblem(Language.PYTHON, Difficulty.NORMAL);
        Problem hardC = persistProblem(Language.C, Difficulty.HARD);

        // easyJava: AC 2번(중복)·CE 1번 → 푼 문제 1개. normalPython: WA만 → 푼 문제 아님. hardC: TLE만.
        persistSubmission(user, easyJava, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(1));
        persistSubmission(user, easyJava, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(2));
        persistSubmission(user, easyJava, Language.JAVA, Verdict.CE, PERIOD_START.plusDays(2));
        persistSubmission(user, normalPython, Language.PYTHON, Verdict.WA, PERIOD_START.plusHours(2));
        persistSubmission(user, hardC, Language.C, Verdict.TLE, PERIOD_START.plusHours(3));

        // 기간 경계 밖: 시작 직전, 종료 시각(배타적 상한이라 제외되어야 함)
        persistSubmission(user, normalPython, Language.PYTHON, Verdict.WA, PERIOD_START.minusHours(1));
        persistSubmission(user, normalPython, Language.PYTHON, Verdict.AC, PERIOD_END);

        var languageCounts = submissionRepository.aggregateLanguageCountsByUserAndPeriod(
                user.getId(), PERIOD_START, PERIOD_END);
        var difficultyCounts = submissionRepository.aggregateDifficultyCountsByUserAndPeriod(
                user.getId(), PERIOD_START, PERIOD_END);
        var wrongTypeCounts = submissionRepository.aggregateWrongVerdictCountsByUserAndPeriod(
                user.getId(), PERIOD_START, PERIOD_END);

        assertThat(languageCounts)
                .extracting(SubmissionRepository.LanguageCount::getLanguage, SubmissionRepository.LanguageCount::getCount)
                .containsExactly(Tuple.tuple(Language.JAVA, 1L));
        assertThat(difficultyCounts)
                .extracting(SubmissionRepository.DifficultyCount::getDifficulty,
                        SubmissionRepository.DifficultyCount::getCount)
                .containsExactly(Tuple.tuple(Difficulty.EASY, 1L));
        assertThat(submissionRepository.countSubmissionsByUserAndPeriod(user.getId(), PERIOD_START, PERIOD_END))
                .isEqualTo(5L);
        assertThat(submissionRepository.countSolvedProblemsByUserAndPeriod(user.getId(), PERIOD_START, PERIOD_END))
                .isEqualTo(1L);

        // AC는 오답 유형이 아니므로 wrongTypeCounts에 없어야 한다.
        assertThat(wrongTypeCounts)
                .extracting(SubmissionRepository.VerdictCount::getVerdict, SubmissionRepository.VerdictCount::getCount)
                .containsExactlyInAnyOrder(
                        Tuple.tuple(Verdict.WA, 1L),
                        Tuple.tuple(Verdict.TLE, 1L),
                        Tuple.tuple(Verdict.CE, 1L));
    }

    @Test
    void 같은_문제를_두_언어로_풀어도_푼_문제_수는_1이고_언어별로는_각각_센다() {
        User user = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.NORMAL);
        persistSubmission(user, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(1));
        persistSubmission(user, problem, Language.PYTHON, Verdict.AC, PERIOD_START.plusHours(2));

        assertThat(submissionRepository.countSolvedProblemsByUserAndPeriod(user.getId(), PERIOD_START, PERIOD_END))
                .isEqualTo(1L);
        assertThat(submissionRepository.aggregateDifficultyCountsByUserAndPeriod(user.getId(), PERIOD_START, PERIOD_END))
                .extracting(SubmissionRepository.DifficultyCount::getCount)
                .containsExactly(1L);
        assertThat(submissionRepository.aggregateLanguageCountsByUserAndPeriod(user.getId(), PERIOD_START, PERIOD_END))
                .extracting(SubmissionRepository.LanguageCount::getLanguage)
                .containsExactlyInAnyOrder(Language.JAVA, Language.PYTHON);
    }

    @Test
    void 제출_수는_PENDING을_제외한다() {
        User user = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);
        persistSubmission(user, problem, Language.JAVA, Verdict.PENDING, PERIOD_START.plusHours(1));
        persistSubmission(user, problem, Language.JAVA, Verdict.WA, PERIOD_START.plusHours(2));

        assertThat(submissionRepository.countSubmissionsByUserAndPeriod(user.getId(), PERIOD_START, PERIOD_END))
                .isEqualTo(1L);
    }

    @Test
    void PENDING_제출은_wrongTypeCounts에서_제외된다() {
        User user = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);

        // 채점이 아직 안 끝난 PENDING은 "오답 유형"이 아니므로 집계에서 빠져야 한다.
        persistSubmission(user, problem, Language.JAVA, Verdict.PENDING, PERIOD_START.plusHours(1));
        persistSubmission(user, problem, Language.JAVA, Verdict.WA, PERIOD_START.plusHours(2));

        var wrongTypeCounts = submissionRepository.aggregateWrongVerdictCountsByUserAndPeriod(
                user.getId(), PERIOD_START, PERIOD_END);

        assertThat(wrongTypeCounts)
                .extracting(SubmissionRepository.VerdictCount::getVerdict, SubmissionRepository.VerdictCount::getCount)
                .containsExactly(Tuple.tuple(Verdict.WA, 1L));
    }

    @Test
    void 기간_내_제출이_없으면_빈_리스트를_반환한다() {
        User user = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);
        persistSubmission(user, problem, Language.JAVA, Verdict.AC, PERIOD_START.minusDays(10));

        var languageCounts = submissionRepository.aggregateLanguageCountsByUserAndPeriod(
                user.getId(), PERIOD_START, PERIOD_END);

        assertThat(languageCounts).isEmpty();
    }

    // ── 내 풀이 기록 (findHistoryByUserId / findDetailByIdAndUserId) ─────────────────────

    private Statistics statistics() {
        return entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    }

    @Test
    void 풀이기록은_본인_제출만_최신순으로_제목과_난이도와_함께_조회한다() {
        User me = persistUser();
        User other = persistUser(1002L, "other@gsm.hs.kr");
        Problem easy = persistProblem(Language.JAVA, Difficulty.EASY, "두 수의 합");
        Problem hard = persistProblem(Language.PYTHON, Difficulty.HARD, "최단 경로");

        persistSubmission(me, easy, Language.JAVA, Verdict.WA, PERIOD_START.plusHours(1));
        persistSubmission(me, hard, Language.PYTHON, Verdict.PENDING, PERIOD_START.plusHours(3));
        persistSubmission(me, easy, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(2));
        persistSubmission(other, easy, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(4));

        Page<SubmissionRepository.SubmissionHistoryRow> page =
                submissionRepository.findHistoryByUserId(me.getId(), null, null, null, PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(3);
        // 최신순: 3시간(PENDING) → 2시간(AC) → 1시간(WA). PENDING도 기록에는 보인다.
        assertThat(page.getContent())
                .extracting(SubmissionRepository.SubmissionHistoryRow::getVerdict,
                        SubmissionRepository.SubmissionHistoryRow::getProblemTitle,
                        SubmissionRepository.SubmissionHistoryRow::getDifficulty)
                .containsExactly(
                        Tuple.tuple(Verdict.PENDING, "최단 경로", Difficulty.HARD),
                        Tuple.tuple(Verdict.AC, "두 수의 합", Difficulty.EASY),
                        Tuple.tuple(Verdict.WA, "두 수의 합", Difficulty.EASY));
    }

    @Test
    void 풀이기록은_페이지_단위로_잘라서_조회한다() {
        User me = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);
        for (int i = 1; i <= 5; i++) {
            persistSubmission(me, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(i));
        }

        Page<SubmissionRepository.SubmissionHistoryRow> second =
                submissionRepository.findHistoryByUserId(me.getId(), null, null, null, PageRequest.of(1, 2));

        assertThat(second.getTotalElements()).isEqualTo(5);
        assertThat(second.getTotalPages()).isEqualTo(3);
        // 최신순 5,4 | 3,2 | 1 — 두 번째 페이지는 3시간, 2시간 제출.
        assertThat(second.getContent())
                .extracting(SubmissionRepository.SubmissionHistoryRow::getSubmittedAt)
                .containsExactly(PERIOD_START.plusHours(3), PERIOD_START.plusHours(2));
    }

    @Test
    void 풀이기록_목록은_문제가_달라도_쿼리가_목록과_count_두_번뿐이다() {
        User me = persistUser();
        for (int i = 1; i <= 5; i++) {
            Problem problem = persistProblem(Language.JAVA, Difficulty.EASY, "문제" + i);
            persistSubmission(me, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(i));
        }
        entityManager.flush();
        entityManager.clear();
        statistics().clear();

        Page<SubmissionRepository.SubmissionHistoryRow> page =
                submissionRepository.findHistoryByUserId(me.getId(), null, null, null, PageRequest.of(0, 2));
        // 제목까지 읽어도 추가 쿼리가 없어야 한다(엔티티 + lazy problem 조회였다면 제출 수만큼 늘어난다).
        page.getContent().forEach(row -> assertThat(row.getProblemTitle()).startsWith("문제"));

        assertThat(statistics().getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    void aiScore는_세_점수의_합이고_피드백이_없으면_null이다() {
        User me = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);
        Submission withFeedback = persistSubmission(me, problem, Language.JAVA, Verdict.AC,
                PERIOD_START.plusHours(2));
        withFeedback.applyFeedback(new BigDecimal("3.00"), new BigDecimal("2.50"), new BigDecimal("1.00"), "좋아요");
        persistSubmission(me, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(1));
        entityManager.flush();
        entityManager.clear();

        var page = submissionRepository.findHistoryByUserId(me.getId(), null, null, null, PageRequest.of(0, 20));

        assertThat(page.getContent().stream().map(row -> SubmissionSummaryResponse.from(row, ContentLang.KO)).toList())
                .extracting(SubmissionSummaryResponse::aiScore)
                .containsExactly(new BigDecimal("6.50"), null);
    }

    @Test
    void 상세는_본인_제출이면_problem을_함께_가져오고_타인_제출이면_빈_결과다() {
        User me = persistUser();
        User other = persistUser(1002L, "other@gsm.hs.kr");
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY, "두 수의 합");
        Submission mine = persistSubmission(me, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(1));
        entityManager.flush();
        entityManager.clear();

        var found = submissionRepository.findDetailByIdAndUserId(mine.getId(), me.getId());

        assertThat(found).isPresent();
        assertThat(Hibernate.isInitialized(found.get().getProblem())).isTrue();
        assertThat(found.get().getProblem().getTitle()).isEqualTo("두 수의 합");
        // 남의 제출과 없는 제출은 구분할 수 없어야 한다(둘 다 빈 결과 → 서비스가 404).
        assertThat(submissionRepository.findDetailByIdAndUserId(mine.getId(), other.getId())).isEmpty();
        assertThat(submissionRepository.findDetailByIdAndUserId(999_999L, me.getId())).isEmpty();
    }

    // ── 문제 상세 통계 (aggregateStatsByProblemId) ─────────────────────────────────────

    @Test
    void 문제_통계는_제출이_0건이면_전부_0이다() {
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);

        SubmissionRepository.ProblemSubmissionStats stats =
                submissionRepository.aggregateStatsByProblemId(problem.getId());

        assertThat(stats.getSubmissionCount()).isZero();
        assertThat(stats.getAcceptedUserCount()).isZero();
        assertThat(stats.getAttemptedUserCount()).isZero();
    }

    @Test
    void 문제_통계는_PENDING을_제출수와_시도자에서_제외한다() {
        User graded = persistUser();
        User pendingOnly = persistUser(1002L, "pending@gsm.hs.kr");
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);
        persistSubmission(graded, problem, Language.JAVA, Verdict.WA, PERIOD_START.plusHours(1));
        persistSubmission(graded, problem, Language.JAVA, Verdict.PENDING, PERIOD_START.plusHours(2));
        persistSubmission(pendingOnly, problem, Language.JAVA, Verdict.PENDING, PERIOD_START.plusHours(3));

        SubmissionRepository.ProblemSubmissionStats stats =
                submissionRepository.aggregateStatsByProblemId(problem.getId());

        assertThat(stats.getSubmissionCount()).isEqualTo(1);
        assertThat(stats.getAttemptedUserCount()).isEqualTo(1);   // PENDING만 있는 유저는 시도자가 아니다
        assertThat(stats.getAcceptedUserCount()).isZero();
    }

    @Test
    void 문제_통계는_같은_유저가_여러_번_정답이어도_1명으로_센다() {
        User solver = persistUser();
        User failer = persistUser(1002L, "failer@gsm.hs.kr");
        Problem problem = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem otherProblem = persistProblem(Language.JAVA, Difficulty.EASY);
        persistSubmission(solver, problem, Language.JAVA, Verdict.WA, PERIOD_START.plusHours(1));
        persistSubmission(solver, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(2));
        persistSubmission(solver, problem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(3));
        persistSubmission(failer, problem, Language.JAVA, Verdict.TLE, PERIOD_START.plusHours(4));
        persistSubmission(failer, otherProblem, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(5));   // 다른 문제

        SubmissionRepository.ProblemSubmissionStats stats =
                submissionRepository.aggregateStatsByProblemId(problem.getId());

        assertThat(stats.getSubmissionCount()).isEqualTo(4);
        assertThat(stats.getAcceptedUserCount()).isEqualTo(1);
        assertThat(stats.getAttemptedUserCount()).isEqualTo(2);
    }

    @Test
    void 배치_통계는_문제별로_단건_통계와_같고_제출없는_문제는_행이_없다() {
        User solver = persistUser();
        User failer = persistUser(1002L, "failer@gsm.hs.kr");
        Problem p1 = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem p2 = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem noSubmission = persistProblem(Language.JAVA, Difficulty.EASY);
        persistSubmission(solver, p1, Language.JAVA, Verdict.WA, PERIOD_START.plusHours(1));
        persistSubmission(solver, p1, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(2));
        persistSubmission(failer, p1, Language.JAVA, Verdict.TLE, PERIOD_START.plusHours(3));
        persistSubmission(failer, p1, Language.JAVA, Verdict.PENDING, PERIOD_START.plusHours(4));   // 제외
        persistSubmission(failer, p2, Language.JAVA, Verdict.AC, PERIOD_START.plusHours(5));

        var rows = submissionRepository.aggregateStatsByProblemIds(
                java.util.List.of(p1.getId(), p2.getId(), noSubmission.getId()));

        assertThat(rows).extracting(SubmissionRepository.ProblemSubmissionStatsRow::getProblemId)
                .containsExactlyInAnyOrder(p1.getId(), p2.getId());
        for (var row : rows) {
            SubmissionRepository.ProblemSubmissionStats single =
                    submissionRepository.aggregateStatsByProblemId(row.getProblemId());
            assertThat(row.getSubmissionCount()).isEqualTo(single.getSubmissionCount());
            assertThat(row.getAcceptedUserCount()).isEqualTo(single.getAcceptedUserCount());
            assertThat(row.getAttemptedUserCount()).isEqualTo(single.getAttemptedUserCount());
        }
    }

    // ── 난이도별 최고 점수 / 오답 노트 ─────────────────────────────────────────────

    /** 실제 서비스(SubmissionService.persist)처럼 이전 제출의 is_latest를 내린 뒤 저장한다. */
    private Submission resubmit(User user, Problem problem, Verdict verdict, String score, int hoursAfterStart) {
        submissionRepository.markPreviousNotLatest(user.getId(), problem.getId());
        Submission submission = new Submission(user, problem, problem.getLanguage(), "print(1)", false);
        submission.updateResult(verdict, new BigDecimal(score));
        ReflectionTestUtils.setField(submission, "submittedAt", PERIOD_START.plusHours(hoursAfterStart));
        entityManager.persist(submission);
        return submission;
    }

    private Page<SubmissionRepository.WrongNoteRow> wrongNotes(User user, Boolean solved) {
        return submissionRepository.findWrongNotesByUserId(user.getId(), solved, PageRequest.of(0, 20));
    }

    @Test
    void 최고점수는_PENDING을_제외하고_제출없는_난이도는_행이_없다() {
        User me = persistUser();
        User other = persistUser(1002L, "other@gsm.hs.kr");
        Problem easy1 = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem easy2 = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem normal = persistProblem(Language.JAVA, Difficulty.NORMAL);
        resubmit(me, easy1, Verdict.AC, "45.50", 1);
        resubmit(me, easy2, Verdict.AC, "52.00", 2);
        resubmit(me, easy2, Verdict.PENDING, "99.00", 3);
        resubmit(me, normal, Verdict.PENDING, "0.00", 4);   // PENDING뿐인 난이도
        resubmit(other, easy1, Verdict.AC, "60.00", 5);     // 타인

        var rows = submissionRepository.aggregateBestScoresByUserId(me.getId());

        assertThat(rows)
                .extracting(SubmissionRepository.DifficultyBestScore::getDifficulty,
                        SubmissionRepository.DifficultyBestScore::getBestScore,
                        SubmissionRepository.DifficultyBestScore::getSolvedCount)
                // easy2는 마지막 제출이 PENDING이라 해결 수에서 빠진다(랭킹과 같은 is_latest 기준).
                .containsExactly(Tuple.tuple(Difficulty.EASY, new BigDecimal("52.00"), 1L));
    }

    @Test
    void 정답후_오답을_재제출하면_최고점수는_남고_해결수에서는_빠진다() {
        User me = persistUser();
        Problem hard = persistProblem(Language.JAVA, Difficulty.HARD);
        resubmit(me, hard, Verdict.AC, "88.00", 1);
        resubmit(me, hard, Verdict.WA, "0.00", 2);

        var rows = submissionRepository.aggregateBestScoresByUserId(me.getId());

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.getBestScore()).isEqualByComparingTo("88.00");
            assertThat(row.getSolvedCount()).isZero();
        });
    }

    @Test
    void 오답노트는_문제당_1행이고_최근_오답이_last로_잡힌다() {
        User me = persistUser();
        Problem problem = persistProblem(Language.JAVA, Difficulty.NORMAL, "두 수의 합");
        resubmit(me, problem, Verdict.WA, "0.00", 1);
        Submission lastWrong = resubmit(me, problem, Verdict.TLE, "0.00", 2);
        resubmit(me, problem, Verdict.PENDING, "0.00", 3);   // 오답이 아니다

        var page = wrongNotes(me, null);

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).singleElement().satisfies(row -> {
            assertThat(row.getProblemId()).isEqualTo(problem.getId());
            assertThat(row.getProblemTitle()).isEqualTo("두 수의 합");
            assertThat(row.getDifficulty()).isEqualTo(Difficulty.NORMAL);
            assertThat(row.getLastVerdict()).isEqualTo(Verdict.TLE);
            assertThat(row.getLastSubmissionId()).isEqualTo(lastWrong.getId());
            assertThat(row.getLastSubmittedAt()).isEqualTo(PERIOD_START.plusHours(2));
            assertThat(row.getSolved()).isFalse();
        });
    }

    @Test
    void 오답노트_solved는_마지막_제출이_AC인지이고_필터로_거를_수_있다() {
        User me = persistUser();
        Problem recovered = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem regressed = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem neverWrong = persistProblem(Language.JAVA, Difficulty.EASY);
        resubmit(me, recovered, Verdict.WA, "0.00", 1);
        resubmit(me, recovered, Verdict.AC, "30.00", 2);     // 오답 → AC
        resubmit(me, regressed, Verdict.AC, "30.00", 3);
        resubmit(me, regressed, Verdict.RE, "0.00", 4);      // AC → 오답
        resubmit(me, neverWrong, Verdict.AC, "30.00", 5);    // 오답 이력 없음

        assertThat(wrongNotes(me, null).getContent())
                .extracting(SubmissionRepository.WrongNoteRow::getProblemId,
                        SubmissionRepository.WrongNoteRow::getLastVerdict,
                        SubmissionRepository.WrongNoteRow::getSolved)
                .containsExactly(
                        Tuple.tuple(regressed.getId(), Verdict.RE, false),
                        Tuple.tuple(recovered.getId(), Verdict.WA, true));

        var unsolved = wrongNotes(me, false);
        assertThat(unsolved.getTotalElements()).isEqualTo(1);
        assertThat(unsolved.getContent())
                .extracting(SubmissionRepository.WrongNoteRow::getProblemId)
                .containsExactly(regressed.getId());

        var solved = wrongNotes(me, true);
        assertThat(solved.getTotalElements()).isEqualTo(1);
        assertThat(solved.getContent())
                .extracting(SubmissionRepository.WrongNoteRow::getProblemId)
                .containsExactly(recovered.getId());
    }

    @Test
    void 오답노트는_타인_제출을_섞지_않는다() {
        User me = persistUser();
        User other = persistUser(1002L, "other@gsm.hs.kr");
        Problem shared = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem othersOnly = persistProblem(Language.JAVA, Difficulty.EASY);
        Submission mine = resubmit(me, shared, Verdict.WA, "0.00", 1);
        resubmit(other, shared, Verdict.CE, "0.00", 2);      // 타인의 더 최근 오답
        resubmit(other, shared, Verdict.AC, "30.00", 3);     // 타인의 정답
        resubmit(other, othersOnly, Verdict.WA, "0.00", 4);

        assertThat(wrongNotes(me, null).getContent()).singleElement().satisfies(row -> {
            assertThat(row.getLastSubmissionId()).isEqualTo(mine.getId());
            assertThat(row.getSolved()).isFalse();
        });
    }

    @Test
    void 오답노트는_최근_오답순_동시각이면_id_역순이고_쿼리는_두_번뿐이다() {
        User me = persistUser();
        Problem first = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem second = persistProblem(Language.JAVA, Difficulty.EASY);
        Problem latest = persistProblem(Language.JAVA, Difficulty.EASY);
        resubmit(me, latest, Verdict.WA, "0.00", 3);
        resubmit(me, first, Verdict.WA, "0.00", 2);
        resubmit(me, second, Verdict.WA, "0.00", 2);   // first와 동시각, id가 더 큼
        entityManager.flush();
        entityManager.clear();
        statistics().clear();

        var page = submissionRepository.findWrongNotesByUserId(me.getId(), null, PageRequest.of(0, 2));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent())
                .extracting(SubmissionRepository.WrongNoteRow::getProblemId)
                .containsExactly(latest.getId(), second.getId());
        assertThat(statistics().getPrepareStatementCount()).isEqualTo(2);
    }
}
