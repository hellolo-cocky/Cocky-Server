package com.cocky.cockyserver.domain.ranking.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.ranking.dto.RankingEntryResponse;
import com.cocky.cockyserver.domain.ranking.dto.RankingView;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

/**
 * rankChange(직전 동일 기간 스냅샷 대비 순위 변화)와 solvedCount(기간 내 AC distinct 문제 수) 검증.
 * 실제 쿼리(JPQL 집계·프로젝션)를 H2로 돌리기 위해 서비스는 mock 없이 리포지토리와 함께 올린다.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Import({JpaAuditingConfig.class, RankingQueryServiceTest.SundayClockConfig.class, RankingQueryService.class})
class RankingQueryServiceTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 7, 6);   // 월
    private static final LocalDate DAY2 = LocalDate.of(2026, 7, 7);

    /**
     * 일요일 정오(KST)로 고정 — 열린 회차도, 진행 중인 주간도 없어 TWO_DAY/WEEKLY가 스냅샷 경로를 탄다.
     * (진행 중인 기간의 실시간 집계는 RankingLiveQueryServiceTest가 검증한다.)
     */
    @org.springframework.boot.test.context.TestConfiguration
    static class SundayClockConfig {
        @org.springframework.context.annotation.Bean
        java.time.Clock clock() {
            return java.time.Clock.fixed(java.time.Instant.parse("2026-12-20T03:00:00Z"),
                    java.time.ZoneId.of("Asia/Seoul"));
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

    private Round persistRound(LocalDate date) {
        Round round = new Round(topic, date, date.atStartOfDay(), date.atTime(23, 59, 59));
        entityManager.persist(round);
        return round;
    }

    private Problem persistProblem(Round round) {
        Problem problem = new Problem(round, "문제", "내용", Language.JAVA, Difficulty.EASY, false);
        entityManager.persist(problem);
        return problem;
    }

    /**
     * SubmissionService.persist()와 같은 순서로 저장한다 — 이전 제출의 is_latest를 먼저 내리고 새 제출을
     * latest=true로 넣는다. 그래야 "마지막 제출만 집계" 규칙이 실제와 같은 데이터에서 검증된다.
     */
    private void submit(User user, Problem problem, Verdict verdict) {
        submissionRepository.markPreviousNotLatest(user.getId(), problem.getId());
        Submission submission = new Submission(user, problem, Language.JAVA, "code", false);
        submission.updateResult(verdict, BigDecimal.ZERO.setScale(2));
        entityManager.persist(submission);
    }

    private void twoDaySnapshot(Round round, User user, int rank) {
        entityManager.persist(new RankingSnapshot(user, round, PeriodType.TWO_DAY, ScopeType.SCHOOL, null, null,
                String.valueOf(round.getId()), rank, new BigDecimal("10.00"), LocalDateTime.of(2026, 7, 8, 0, 0)));
    }

    private void weeklySnapshot(LocalDate monday, User user, int rank) {
        entityManager.persist(new RankingSnapshot(user, null, PeriodType.WEEKLY, ScopeType.SCHOOL, monday,
                monday.plusDays(5), monday.toString(), rank, new BigDecimal("10.00"), monday.plusDays(6).atStartOfDay()));
    }

    private Map<Long, RankingEntryResponse> byUserId(List<RankingEntryResponse> entries) {
        return entries.stream().collect(Collectors.toMap(RankingEntryResponse::userId, e -> e));
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void rankChange는_상승_하락_유지를_부호로_나타내고_신규_유저는_null이다() {
        Round previous = persistRound(DAY1);
        Round latest = persistRound(DAY2);
        twoDaySnapshot(previous, a, 1);
        twoDaySnapshot(previous, b, 2);
        twoDaySnapshot(previous, c, 3);
        twoDaySnapshot(latest, b, 1);   // 2 → 1: +1 상승
        twoDaySnapshot(latest, a, 2);   // 1 → 2: -1 하락
        twoDaySnapshot(latest, c, 3);   // 3 → 3: 0 유지
        twoDaySnapshot(latest, d, 4);   // 직전에 없음: null
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        // 기존 정렬(rank 오름차순) 유지
        assertThat(entries).extracting(RankingEntryResponse::userId)
                .containsExactly(b.getId(), a.getId(), c.getId(), d.getId());
        Map<Long, RankingEntryResponse> byUser = byUserId(entries);
        assertThat(byUser.get(b.getId()).rankChange()).isEqualTo(1);
        assertThat(byUser.get(a.getId()).rankChange()).isEqualTo(-1);
        assertThat(byUser.get(c.getId()).rankChange()).isZero();
        assertThat(byUser.get(d.getId()).rankChange()).isNull();
    }

    @Test
    void 직전_스냅샷이_없으면_전원_rankChange가_null이다() {
        Round latest = persistRound(DAY2);
        twoDaySnapshot(latest, a, 1);
        twoDaySnapshot(latest, b, 2);
        flushAndClear();

        List<RankingEntryResponse> entries = rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        assertThat(entries).hasSize(2).allSatisfy(e -> assertThat(e.rankChange()).isNull());
    }

    @Test
    void solvedCount는_해당_라운드에서_AC를_받은_distinct_문제_수다() {
        Round previous = persistRound(DAY1);
        Round latest = persistRound(DAY2);
        Problem p1 = persistProblem(latest);
        Problem p2 = persistProblem(latest);
        Problem p3 = persistProblem(latest);
        Problem old = persistProblem(previous);
        submit(a, p1, Verdict.AC);
        submit(a, p1, Verdict.AC);    // 같은 문제 재정답 → 1개로
        submit(a, p2, Verdict.WA);
        submit(a, p2, Verdict.AC);    // 오답 후 정답 → 해결
        submit(a, p3, Verdict.WA);    // 미해결
        submit(a, old, Verdict.AC);   // 다른 라운드 → 제외
        submit(b, p1, Verdict.PENDING);
        twoDaySnapshot(latest, a, 1);
        twoDaySnapshot(latest, b, 2);
        flushAndClear();

        Map<Long, RankingEntryResponse> byUser =
                byUserId(rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL));

        assertThat(byUser.get(a.getId()).solvedCount()).isEqualTo(2);
        assertThat(byUser.get(b.getId()).solvedCount()).isZero();   // AC 없음 → 0
    }

    @Test
    void 정답_후_오답을_재제출한_문제는_solvedCount에서_빠진다() {
        Round latest = persistRound(DAY2);
        Problem kept = persistProblem(latest);
        Problem regressed = persistProblem(latest);
        submit(a, kept, Verdict.AC);
        submit(a, regressed, Verdict.AC);
        submit(a, regressed, Verdict.WA);   // 마지막 제출이 WA → 점수와 마찬가지로 미해결
        twoDaySnapshot(latest, a, 1);
        flushAndClear();

        Map<Long, RankingEntryResponse> byUser =
                byUserId(rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL));

        assertThat(byUser.get(a.getId()).solvedCount()).isEqualTo(1);
    }

    @Test
    void WEEKLY는_직전_주_스냅샷과_비교하고_solvedCount는_그_주_라운드만_센다() {
        LocalDate thisMonday = DAY1;
        LocalDate lastMonday = DAY1.minusWeeks(1);
        Problem thisWeek = persistProblem(persistRound(thisMonday.plusDays(2)));
        Problem lastWeek = persistProblem(persistRound(lastMonday.plusDays(2)));
        submit(a, thisWeek, Verdict.AC);
        submit(a, lastWeek, Verdict.AC);
        weeklySnapshot(lastMonday, a, 3);
        weeklySnapshot(thisMonday, a, 1);
        weeklySnapshot(thisMonday, b, 2);
        flushAndClear();

        Map<Long, RankingEntryResponse> byUser =
                byUserId(rankingQueryService.getRanking(PeriodType.WEEKLY, ScopeType.SCHOOL));

        assertThat(byUser.get(a.getId()).rankChange()).isEqualTo(2);
        assertThat(byUser.get(b.getId()).rankChange()).isNull();
        assertThat(byUser.get(a.getId()).solvedCount()).isEqualTo(1);
    }

    @Test
    void 유저_수와_무관하게_쿼리_수가_고정이다() {
        Round previous = persistRound(DAY1);
        Round latest = persistRound(DAY2);
        for (User user : List.of(a, b, c, d)) {
            twoDaySnapshot(previous, user, user.getId().intValue());
            twoDaySnapshot(latest, user, user.getId().intValue());
        }
        flushAndClear();
        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        // 진행 중 회차 조회(없음 → 스냅샷 경로), 최신 라운드 id, 현재 스냅샷(join fetch user), 직전 라운드 id,
        // 직전 순위 Map, solvedCount group by = 6
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(6);
    }

    @Test
    void 회차를_날짜_순서와_다르게_만들어도_회차_날짜가_가장_늦은_회차가_최신이다() {
        // id는 DAY2 회차가 더 작지만 날짜는 DAY2가 더 늦다 — 날짜 기준 최신은 DAY2 회차여야 한다.
        Round later = persistRound(DAY2);
        Round earlier = persistRound(DAY1);
        twoDaySnapshot(later, a, 1);
        twoDaySnapshot(earlier, a, 3);
        flushAndClear();

        RankingView view = rankingQueryService.getRankingView(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        assertThat(view.roundId()).isEqualTo(later.getId());
        assertThat(view.roundDate()).isEqualTo(DAY2);
        // 직전 회차(DAY1)는 순위 3 → 현재 순위 1이라 rankChange는 +2(상승)다. id 기준이었다면 부호가 거꾸로다.
        assertThat(view.entries().get(0).rankChange()).isEqualTo(2);
    }

    @Test
    void 스냅샷_랭킹_응답은_live가_false이고_회차_정보와_계산_시각을_담는다() {
        Round round = persistRound(DAY1);
        twoDaySnapshot(round, a, 1);
        flushAndClear();

        RankingView view = rankingQueryService.getRankingView(PeriodType.TWO_DAY, ScopeType.SCHOOL);

        assertThat(view.live()).isFalse();
        assertThat(view.roundId()).isEqualTo(round.getId());
        assertThat(view.roundDate()).isEqualTo(DAY1);
        assertThat(view.calculatedAt()).isEqualTo(LocalDateTime.of(2026, 7, 8, 0, 0));
    }

    @Test
    void 주간_스냅샷_응답은_기간_시작과_끝을_담는다() {
        weeklySnapshot(DAY1, a, 1);
        flushAndClear();

        RankingView view = rankingQueryService.getRankingView(PeriodType.WEEKLY, ScopeType.SCHOOL);

        assertThat(view.live()).isFalse();
        assertThat(view.periodStart()).isEqualTo(DAY1);
        assertThat(view.periodEnd()).isEqualTo(DAY1.plusDays(5));
        assertThat(view.roundId()).isNull();
    }

    @Test
    void 스냅샷이_없으면_모든_기간에서_빈_목록을_돌려준다() {
        assertThat(rankingQueryService.getRanking(PeriodType.TWO_DAY, ScopeType.SCHOOL)).isEmpty();
        assertThat(rankingQueryService.getRanking(PeriodType.WEEKLY, ScopeType.SCHOOL)).isEmpty();
        assertThat(rankingQueryService.getRanking(PeriodType.MONTHLY, ScopeType.SCHOOL)).isEmpty();
    }
}
