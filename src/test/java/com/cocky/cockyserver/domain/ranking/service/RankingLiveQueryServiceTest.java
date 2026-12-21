package com.cocky.cockyserver.domain.ranking.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.ranking.dto.RankingEntryResponse;
import com.cocky.cockyserver.domain.ranking.entity.RankingSnapshot;
import com.cocky.cockyserver.domain.ranking.entity.ScopeType;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.global.config.JpaAuditingConfig;
import com.cocky.cockyserver.global.entity.PeriodType;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * 진행 중인 회차·주간·월간은 스냅샷 없이 submission에서 바로 집계한다(QA: 진행 중 기간이 빈 배열).
 * 시계를 2026-12-23(수) 12:00 KST로 고정한다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, RankingQueryService.class, RankingLiveQueryServiceTest.FixedClockConfig.class})
class RankingLiveQueryServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);     // 수
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);    // 이번 주 월
    private static final LocalDate LAST_MONTH_DAY = LocalDate.of(2026, 11, 30);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-23T03:00:00Z"), KST); // 12:00 KST
        }
    }

    @Autowired
    private RankingQueryService rankingQueryService;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private SubmissionRepository submissionRepository;

    private Topic topic;
    private User a;
    private User b;
    private User c;
    private User d;

    @BeforeEach
    void setUp() {
        topic = new Topic("구현", 1);
        entityManager.persist(topic);
        a = persistUser(1L, "a");
        b = persistUser(2L, "b");
        c = persistUser(3L, "c");
        d = persistUser(4L, "d");
    }

    private User persistUser(Long datagsmId, String name) {
        User user = new User(datagsmId, name + "@gsm.hs.kr", name, 2, 3, datagsmId.intValue(), "SW과", Role.STUDENT);
        entityManager.persist(user);
        return user;
    }

    private Round persistRound(LocalDate date, boolean active) {
        Round round = new Round(topic, date, date.atStartOfDay(), date.atTime(23, 59, 59));
        if (active) {
            round.activate();
        }
        entityManager.persist(round);
        return round;
    }

    private Problem persistProblem(Round round) {
        Problem problem = new Problem(round, "문제", "내용", Language.JAVA, Difficulty.EASY, false);
        entityManager.persist(problem);
        return problem;
    }

    private void submit(User user, Problem problem, Verdict verdict, String score) {
        submissionRepository.markPreviousNotLatest(user.getId(), problem.getId());
        Submission submission = new Submission(user, problem, Language.JAVA, "code", false);
        submission.updateResult(verdict, new BigDecimal(score));
        entityManager.persist(submission);
    }

    private void twoDaySnapshot(Round round, User user, int rank) {
        entityManager.persist(new RankingSnapshot(user, round, PeriodType.TWO_DAY, ScopeType.SCHOOL, null, null,
                String.valueOf(round.getId()), rank, new BigDecimal("10.00"), LocalDateTime.of(2026, 12, 23, 0, 0)));
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void 진행_중인_회차는_스냅샷이_없어도_submission에서_바로_집계한다() {
        Round current = persistRound(TODAY, true);
        Problem p1 = persistProblem(current);
        Problem p2 = persistProblem(current);
        submit(a, p1, Verdict.AC, "10.00");
        submit(a, p2, Verdict.AC, "10.00");
        submit(b, p1, Verdict.AC, "10.00");
        submit(c, p1, Verdict.AC, "10.00");   // b와 동점
        submit(d, p1, Verdict.PENDING, "0.00"); // PENDING은 제외
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        assertThat(entries).extracting(RankingEntryResponse::userId)
                .containsExactly(a.getId(), b.getId(), c.getId());
        assertThat(entries).extracting(RankingEntryResponse::rank).containsExactly(1, 2, 2);
        assertThat(entries.get(0).score()).isEqualByComparingTo("20.00");
        assertThat(entries.get(0).solvedCount()).isEqualTo(2);
        assertThat(entries.get(1).solvedCount()).isEqualTo(1);
        assertThat(entries).extracting(RankingEntryResponse::rankChange).containsOnlyNulls(); // 직전 스냅샷 없음
    }

    @Test
    void 정답_후_오답을_재제출하면_마지막_제출_기준으로_점수가_빠진다() {
        Round current = persistRound(TODAY, true);
        Problem p1 = persistProblem(current);
        submit(a, p1, Verdict.AC, "10.00");
        submit(a, p1, Verdict.WA, "0.00");
        submit(b, p1, Verdict.AC, "10.00");
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        assertThat(entries).extracting(RankingEntryResponse::userId).containsExactly(b.getId(), a.getId());
        assertThat(entries.get(1).score()).isEqualByComparingTo("0.00");
        assertThat(entries.get(1).solvedCount()).isZero();
    }

    @Test
    void 실시간_순위의_rankChange는_가장_최근_마감_스냅샷과_비교한다() {
        Round closed = persistRound(TODAY.minusDays(1), true);
        twoDaySnapshot(closed, a, 1);
        twoDaySnapshot(closed, b, 2);
        Round current = persistRound(TODAY, true);
        Problem p1 = persistProblem(current);
        submit(b, p1, Verdict.AC, "10.00");
        submit(a, p1, Verdict.WA, "0.00");
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        assertThat(entries).extracting(RankingEntryResponse::userId).containsExactly(b.getId(), a.getId());
        assertThat(entries.get(0).rankChange()).isEqualTo(1);   // 2 → 1
        assertThat(entries.get(1).rankChange()).isEqualTo(-1);  // 1 → 2
    }

    @Test
    void 진행_중인_회차가_없으면_가장_최근_마감_스냅샷을_돌려준다() {
        Round closed = persistRound(TODAY.minusDays(1), true);
        twoDaySnapshot(closed, a, 1);
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        assertThat(entries).extracting(RankingEntryResponse::userId).containsExactly(a.getId());
    }

    @Test
    void 진행_중인_회차의_집계가_비면_지난_스냅샷이_아니라_빈_목록을_돌려준다() {
        Round closed = persistRound(TODAY.minusDays(1), true);
        twoDaySnapshot(closed, a, 1);
        persistProblem(persistRound(TODAY, true));
        flushAndClear();

        assertThat(rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL)).isEmpty();
    }

    @Test
    void 주간은_이번_주_월_토_라운드만_합산한다() {
        Problem monday = persistProblem(persistRound(MONDAY, true));
        Problem today = persistProblem(persistRound(TODAY, true));
        Problem lastWeek = persistProblem(persistRound(MONDAY.minusDays(2), true));
        submit(a, monday, Verdict.AC, "10.00");
        submit(a, today, Verdict.AC, "10.00");
        submit(a, lastWeek, Verdict.AC, "10.00");   // 지난주 → 제외
        submit(b, today, Verdict.AC, "10.00");
        submit(c, today, Verdict.PENDING, "0.00");
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.WEEKLY, ScopeType.SCHOOL);

        assertThat(entries).extracting(RankingEntryResponse::userId).containsExactly(a.getId(), b.getId());
        assertThat(entries.get(0).score()).isEqualByComparingTo("20.00");
        assertThat(entries.get(0).solvedCount()).isEqualTo(2);
    }

    @Test
    void 월간은_이번_달_라운드만_합산한다() {
        Problem thisMonth = persistProblem(persistRound(TODAY, true));
        Problem lastMonth = persistProblem(persistRound(LAST_MONTH_DAY, true));
        submit(a, thisMonth, Verdict.AC, "10.00");
        submit(a, lastMonth, Verdict.AC, "10.00");   // 지난달 → 제외
        submit(b, lastMonth, Verdict.AC, "10.00");   // 지난달만 → 목록에 없음
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.MONTHLY, ScopeType.SCHOOL);

        assertThat(entries).extracting(RankingEntryResponse::userId).containsExactly(a.getId());
        assertThat(entries.get(0).score()).isEqualByComparingTo("10.00");
    }
}
