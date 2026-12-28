package com.cocky.cockyserver.domain.feedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cocky.cockyserver.ai.dto.Difficulty;
import com.cocky.cockyserver.ai.dto.Language;
import com.cocky.cockyserver.ai.dto.PeriodStats;
import com.cocky.cockyserver.ai.port.PeriodFeedbackProvider;
import com.cocky.cockyserver.domain.feedback.FeedbackPeriod;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.round.repository.RoundRepository;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.topic.repository.TopicRepository;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * {@link FeedbackService#resolveWindow} 기간 경계 계산 회귀 테스트. 실제로 어떤 [start, end)
 * 구간이 집계 쿼리에 전달됐는지는 {@code aggregateLanguageCountsByUserAndPeriod} 호출 인자를
 * 캡처해서 확인한다 — 세 집계 쿼리(언어/난이도/오답유형)가 전부 같은 window를 쓰므로 하나만
 * 확인해도 충분하다.
 */
class FeedbackServiceTest {

    // CI/로컬 timezone에 따라 주간 윈도우 테스트의 요일이 밀리지 않도록 고정 zone을 쓴다.
    private static final ZoneId TEST_ZONE = ZoneOffset.UTC;

    private FeedbackService serviceAt(LocalDateTime now, SubmissionRepository submissionRepository,
                                       RoundRepository roundRepository) {
        Clock clock = Clock.fixed(now.atZone(TEST_ZONE).toInstant(), TEST_ZONE);
        TopicRepository topicRepository = mock(TopicRepository.class);
        PeriodFeedbackProvider periodFeedbackProvider = mock(PeriodFeedbackProvider.class);
        return new FeedbackService(submissionRepository, roundRepository, topicRepository,
                periodFeedbackProvider, clock);
    }

    /** 주어진 시각(now)에 WEEKLY 집계를 호출했을 때 실제로 쓰인 [start, end)를 반환한다. */
    private LocalDateTime[] weeklyWindow(LocalDateTime now) {
        return window(now, FeedbackPeriod.WEEKLY);
    }

    /** 주어진 시각(now)에 MONTHLY 집계를 호출했을 때 실제로 쓰인 [start, end)를 반환한다. */
    private LocalDateTime[] monthlyWindow(LocalDateTime now) {
        return window(now, FeedbackPeriod.MONTHLY);
    }

    private LocalDateTime[] window(LocalDateTime now, FeedbackPeriod period) {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        // nextTopic 계산(WEEKLY/MONTHLY 공통 경로)이 라운드를 조회하므로, 이 테스트의 관심사인
        // 기간 경계 계산과는 무관하게 빈 결과로 흘려보낸다.
        when(roundRepository.findTopRoundWithProblems()).thenReturn(Optional.empty());
        when(submissionRepository.aggregateLanguageCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(List.of());
        when(submissionRepository.aggregateDifficultyCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(List.of());
        when(submissionRepository.aggregateWrongVerdictCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(List.of());

        serviceAt(now, submissionRepository, roundRepository).aggregateStats(1L, period);

        ArgumentCaptor<LocalDateTime> startCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> endCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(submissionRepository).aggregateLanguageCountsByUserAndPeriod(
                eq(1L), startCaptor.capture(), endCaptor.capture());
        return new LocalDateTime[] {startCaptor.getValue(), endCaptor.getValue()};
    }

    // 2026-07-08은 수요일(RoundSchedulerServiceTest와 동일 기준일) → 7/6 월, 7/11 토, 7/12 일, 7/13 월.

    @Test
    void WEEKLY_일요일_호출_시_방금_끝난_월요일부터_토요일까지_집계한다() {
        LocalDateTime[] window = weeklyWindow(LocalDateTime.of(2026, 7, 12, 10, 0)); // 일요일

        assertThat(window[0]).isEqualTo(LocalDateTime.of(2026, 7, 6, 0, 0));
        assertThat(window[1]).isEqualTo(LocalDateTime.of(2026, 7, 12, 0, 0));
    }

    @Test
    void WEEKLY_수요일_호출_시_이번주_월요일부터_토요일까지_집계한다() {
        LocalDateTime[] window = weeklyWindow(LocalDateTime.of(2026, 7, 8, 15, 0)); // 수요일

        assertThat(window[0]).isEqualTo(LocalDateTime.of(2026, 7, 6, 0, 0));
        assertThat(window[1]).isEqualTo(LocalDateTime.of(2026, 7, 12, 0, 0));
    }

    @Test
    void WEEKLY_월요일과_토요일_호출도_같은_이번주_구간이다() {
        LocalDateTime[] monday = weeklyWindow(LocalDateTime.of(2026, 7, 6, 0, 30));
        LocalDateTime[] saturday = weeklyWindow(LocalDateTime.of(2026, 7, 11, 9, 0));

        assertThat(monday).containsExactly(LocalDateTime.of(2026, 7, 6, 0, 0), LocalDateTime.of(2026, 7, 12, 0, 0));
        assertThat(saturday).containsExactly(LocalDateTime.of(2026, 7, 6, 0, 0), LocalDateTime.of(2026, 7, 12, 0, 0));
    }

    @Test
    void MONTHLY_호출_요일과_무관하게_이번달_1일부터_말일까지_집계한다() {
        LocalDateTime[] wednesdayCall = monthlyWindow(LocalDateTime.of(2026, 7, 8, 12, 0));
        LocalDateTime[] saturdayCall = monthlyWindow(LocalDateTime.of(2026, 7, 11, 12, 0));

        LocalDateTime expectedStart = LocalDateTime.of(2026, 7, 1, 0, 0);
        LocalDateTime expectedEnd = LocalDateTime.of(2026, 8, 1, 0, 0);
        assertThat(wednesdayCall).containsExactly(expectedStart, expectedEnd);
        assertThat(saturdayCall).containsExactly(expectedStart, expectedEnd);
    }

    @Test
    void ROUND는_열려_있는_회차가_있으면_그_회차를_마감된_회차보다_우선한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        stubEmptyAggregates(submissionRepository);
        LocalDateTime now = LocalDateTime.of(2026, 7, 8, 12, 0);
        com.cocky.cockyserver.domain.round.entity.Round open = new com.cocky.cockyserver.domain.round.entity.Round(
                new Topic("t", 1), now.toLocalDate(), now.toLocalDate().atStartOfDay(),
                now.toLocalDate().atTime(23, 59, 59));
        when(roundRepository.findOpenRound(now))
                .thenReturn(Optional.of(open));

        serviceAt(now, submissionRepository, roundRepository).aggregateStats(1L, FeedbackPeriod.ROUND);

        verify(submissionRepository).aggregateLanguageCountsByUserAndPeriod(
                1L, now.toLocalDate().atStartOfDay(), now.toLocalDate().atTime(23, 59, 59));
        verify(roundRepository, never()).findTopClosedRoundWithProblems(any());
    }

    // ── 여기부터 aggregateStats() 관련 테스트: enum 매핑 / resolveNextTopic 분기.
    // window()와 달리 topicRepository도 검증 대상이라 직접 mock을 만들어 넘긴다.

    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 7, 8, 12, 0); // 수요일

    private FeedbackService newService(SubmissionRepository submissionRepository,
                                        RoundRepository roundRepository, TopicRepository topicRepository) {
        Clock clock = Clock.fixed(FIXED_NOW.atZone(TEST_ZONE).toInstant(), TEST_ZONE);
        PeriodFeedbackProvider periodFeedbackProvider = mock(PeriodFeedbackProvider.class);
        return new FeedbackService(submissionRepository, roundRepository, topicRepository,
                periodFeedbackProvider, clock);
    }

    /** 세 집계 쿼리를 전부 빈 리스트로 스텁한다 — enum 매핑/resolveNextTopic 테스트에서 관심 없는 축은 이걸로 무시. */
    private void stubEmptyAggregates(SubmissionRepository submissionRepository) {
        when(submissionRepository.aggregateLanguageCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(List.of());
        when(submissionRepository.aggregateDifficultyCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(List.of());
        when(submissionRepository.aggregateWrongVerdictCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(List.of());
    }

    private SubmissionRepository.LanguageCount languageCount(
            com.cocky.cockyserver.domain.problem.entity.Language language, long count) {
        SubmissionRepository.LanguageCount row = mock(SubmissionRepository.LanguageCount.class);
        when(row.getLanguage()).thenReturn(language);
        when(row.getCount()).thenReturn(count);
        return row;
    }

    private SubmissionRepository.DifficultyCount difficultyCount(
            com.cocky.cockyserver.domain.problem.entity.Difficulty difficulty, long count) {
        SubmissionRepository.DifficultyCount row = mock(SubmissionRepository.DifficultyCount.class);
        when(row.getDifficulty()).thenReturn(difficulty);
        when(row.getCount()).thenReturn(count);
        return row;
    }

    private SubmissionRepository.VerdictCount verdictCount(Verdict verdict, long count) {
        SubmissionRepository.VerdictCount row = mock(SubmissionRepository.VerdictCount.class);
        when(row.getVerdict()).thenReturn(verdict);
        when(row.getCount()).thenReturn(count);
        return row;
    }

    // Projection이 domain enum을 반환하므로 알 수 없는 enum 값은 재현할 수 없다.

    @Test
    void 언어별_집계가_ai_Language로_정상_변환된다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        // 주의: helper(languageCount 등) 내부에도 when(...).thenReturn(...)이 있어서, 이 List.of(...)를
        // 바깥 when(...).thenReturn(...) 인자 자리에서 바로 평가하면 Mockito의 "ongoing stubbing" 슬롯이
        // 바깥 when()이 끝나기 전에 안쪽 when()에 뺏겨 UnfinishedStubbingException이 난다. 그래서 리스트를
        // 먼저 로컬 변수로 완성한 뒤 넘긴다.
        List<SubmissionRepository.LanguageCount> rows = List.of(
                languageCount(com.cocky.cockyserver.domain.problem.entity.Language.PYTHON, 3),
                languageCount(com.cocky.cockyserver.domain.problem.entity.Language.C, 1),
                languageCount(com.cocky.cockyserver.domain.problem.entity.Language.JAVA, 2));
        when(submissionRepository.aggregateLanguageCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(rows);
        when(roundRepository.findTopRoundWithProblems()).thenReturn(Optional.empty());

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.languageCounts()).containsExactlyInAnyOrderEntriesOf(
                Map.of(Language.PYTHON, 3, Language.C, 1, Language.JAVA, 2));
    }

    @Test
    void 난이도별_집계가_ai_Difficulty로_정상_변환된다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        List<SubmissionRepository.DifficultyCount> rows = List.of(
                difficultyCount(com.cocky.cockyserver.domain.problem.entity.Difficulty.EASY, 4),
                difficultyCount(com.cocky.cockyserver.domain.problem.entity.Difficulty.NORMAL, 5),
                difficultyCount(com.cocky.cockyserver.domain.problem.entity.Difficulty.HARD, 1));
        when(submissionRepository.aggregateDifficultyCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(rows);
        when(roundRepository.findTopRoundWithProblems()).thenReturn(Optional.empty());

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.difficultyCounts()).containsExactlyInAnyOrderEntriesOf(
                Map.of(Difficulty.EASY, 4, Difficulty.NORMAL, 5, Difficulty.HARD, 1));
    }

    @Test
    void 오답유형별_집계는_verdict_name을_키로_사용한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        List<SubmissionRepository.VerdictCount> rows = List.of(verdictCount(Verdict.WA, 2), verdictCount(Verdict.TLE, 1));
        when(submissionRepository.aggregateWrongVerdictCountsByUserAndPeriod(any(), any(), any()))
                .thenReturn(rows);
        when(roundRepository.findTopRoundWithProblems()).thenReturn(Optional.empty());

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.wrongTypeCounts()).containsExactlyInAnyOrderEntriesOf(Map.of("WA", 2, "TLE", 1));
    }

    @Test
    void 집계_결과가_비어있으면_세_Map_모두_빈_Map을_반환한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        when(roundRepository.findTopRoundWithProblems()).thenReturn(Optional.empty());

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.languageCounts()).isEmpty();
        assertThat(stats.difficultyCounts()).isEmpty();
        assertThat(stats.wrongTypeCounts()).isEmpty();
    }

    // ── resolveNextTopic 분기.

    @Test
    void ROUND_기간은_다음_주제를_조회하지_않고_null을_반환한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        Topic topic = new Topic("주제", 3);
        Round closedRound = new Round(topic, LocalDate.of(2026, 7, 6),
                LocalDateTime.of(2026, 7, 6, 0, 0), LocalDateTime.of(2026, 7, 7, 0, 0));
        when(roundRepository.findTopRoundWithProblemsBefore(any()))
                .thenReturn(Optional.of(closedRound));

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.ROUND);

        assertThat(stats.nextTopic()).isNull();
        verify(roundRepository, never()).findTopRoundWithProblems();
    }

    @Test
    void 최근_마감된_라운드가_없으면_다음_주제는_null이다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        when(roundRepository.findTopRoundWithProblemsBefore(any())).thenReturn(Optional.empty());

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.nextTopic()).isNull();
        verify(roundRepository, never()).findTopRoundWithProblems();
    }

    @Test
    void 다음_주차_주제가_아직_없으면_null을_반환한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        Topic currentTopic = new Topic("3주차_주제", 3);
        Round closedRound = new Round(currentTopic, LocalDate.of(2026, 7, 6),
                LocalDateTime.of(2026, 7, 6, 0, 0), LocalDateTime.of(2026, 7, 7, 0, 0));
        when(roundRepository.findTopRoundWithProblemsBefore(any()))
                .thenReturn(Optional.of(closedRound));
        when(topicRepository.findByTopicOrder(7)).thenReturn(Optional.empty());

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.nextTopic()).isNull();
        verify(roundRepository, never()).findTopRoundWithProblems();
    }

    @Test
    void 다음_주차_주제_이름을_정상적으로_반환한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        Topic currentTopic = new Topic("3주차_주제", 3);
        Round closedRound = new Round(currentTopic, LocalDate.of(2026, 7, 6),
                LocalDateTime.of(2026, 7, 6, 0, 0), LocalDateTime.of(2026, 7, 7, 0, 0));
        when(roundRepository.findTopRoundWithProblemsBefore(any()))
                .thenReturn(Optional.of(closedRound));
        when(topicRepository.findByTopicOrder(7)).thenReturn(Optional.of(new Topic("7주차_주제", 7)));

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.nextTopic()).isEqualTo("7주차_주제");
        verify(roundRepository, never()).findTopRoundWithProblems();
    }

    @Test
    void 팔주차_수요일이면_네_칸_뒤인_사주차로_순환하여_다음_주제를_조회한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        Topic currentTopic = new Topic("8주차_주제", 8);
        Round closedRound = new Round(currentTopic, LocalDate.of(2026, 7, 6),
                LocalDateTime.of(2026, 7, 6, 0, 0), LocalDateTime.of(2026, 7, 7, 0, 0));
        when(roundRepository.findTopRoundWithProblemsBefore(any()))
                .thenReturn(Optional.of(closedRound));
        when(topicRepository.findByTopicOrder(4)).thenReturn(Optional.of(new Topic("4주차_주제", 4)));

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.nextTopic()).isEqualTo("4주차_주제");
        verify(topicRepository).findByTopicOrder(4);
        verify(roundRepository, never()).findTopRoundWithProblems();
    }

    /** 수요일(FIXED_NOW) 기준 월요일 회차 주제 = 오늘 순번 + 남은 회차(목·금·토 3) + 1. 마감 여부와 무관하다. */
    @Test
    void 화요일에_본_주간_총평은_다음주_월요일_주제를_추천한다() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        RoundRepository roundRepository = mock(RoundRepository.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        stubEmptyAggregates(submissionRepository);
        // 오늘(수) 회차 topicOrder 2 → 목3 금4 토5 → 다음 월요일 6
        Round today = new Round(new Topic("2주차_주제", 2), LocalDate.of(2026, 7, 8),
                LocalDateTime.of(2026, 7, 8, 0, 0), LocalDateTime.of(2026, 7, 8, 23, 59, 59));
        when(roundRepository.findTopRoundWithProblemsBefore(any())).thenReturn(Optional.of(today));
        when(topicRepository.findByTopicOrder(6)).thenReturn(Optional.of(new Topic("6주차_주제", 6)));

        PeriodStats stats = newService(submissionRepository, roundRepository, topicRepository)
                .aggregateStats(1L, FeedbackPeriod.WEEKLY);

        assertThat(stats.nextTopic()).isEqualTo("6주차_주제");
    }

    @Test
    void AI_포트에는_FeedbackPeriod가_이름이_같은_ai_Period로_변환되어_넘어간다() {
        for (FeedbackPeriod period : FeedbackPeriod.values()) {
            SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
            RoundRepository roundRepository = mock(RoundRepository.class);
            TopicRepository topicRepository = mock(TopicRepository.class);
            PeriodFeedbackProvider provider = mock(PeriodFeedbackProvider.class);
            Clock clock = Clock.fixed(FIXED_NOW.atZone(TEST_ZONE).toInstant(), TEST_ZONE);
            FeedbackService service = new FeedbackService(
                    submissionRepository, roundRepository, topicRepository, provider, clock);

            stubEmptyAggregates(submissionRepository);
            // ROUND는 열린/마감 회차가 있어야 집계 구간이 생긴다.
            when(roundRepository.findOpenRound(any()))
                    .thenReturn(Optional.of(new com.cocky.cockyserver.domain.round.entity.Round(
                            new Topic("t", 1), FIXED_NOW.toLocalDate(), FIXED_NOW.toLocalDate().atStartOfDay(),
                            FIXED_NOW.toLocalDate().atTime(23, 59, 59))));
            SubmissionRepository.LanguageCount javaRow =
                    languageCount(com.cocky.cockyserver.domain.problem.entity.Language.JAVA, 1);
            when(submissionRepository.aggregateLanguageCountsByUserAndPeriod(any(), any(), any()))
                    .thenReturn(List.of(javaRow));
            when(submissionRepository.countSubmissionsByUserAndPeriod(any(), any(), any())).thenReturn(1L);
            when(provider.summarize(any(), any(), any())).thenReturn(aiFeedback(period));

            service.getPeriodicFeedbackWithStats(1L, period, ContentLang.KO);

            // API enum이 아니라 AI 모듈 계약 타입(ai.dto.Period)이 포트에 넘어가야 한다.
            verify(provider).summarize(eq(com.cocky.cockyserver.ai.dto.Period.valueOf(period.name())), any(), any());
        }
    }

    // ── AI 총평: 기록 없음 / 캐시 / 실패 흡수

    private static com.cocky.cockyserver.ai.dto.PeriodFeedback aiFeedback(FeedbackPeriod period) {
        return new com.cocky.cockyserver.ai.dto.PeriodFeedback(
                com.cocky.cockyserver.ai.dto.Period.valueOf(period.name()), "총평", null);
    }

    private static class Fixture {
        final SubmissionRepository submissions = mock(SubmissionRepository.class);
        final PeriodFeedbackProvider provider = mock(PeriodFeedbackProvider.class);
        final FeedbackService service;

        Fixture(FeedbackServiceTest t) {
            service = new FeedbackService(submissions, mock(RoundRepository.class), mock(TopicRepository.class),
                    provider, Clock.fixed(FIXED_NOW.atZone(TEST_ZONE).toInstant(), TEST_ZONE));
            t.stubEmptyAggregates(submissions);
        }

        void solved(long javaCount) {
            SubmissionRepository.LanguageCount row = mockLanguageCount(javaCount);
            when(submissions.aggregateLanguageCountsByUserAndPeriod(any(), any(), any())).thenReturn(List.of(row));
            when(submissions.countSubmissionsByUserAndPeriod(any(), any(), any())).thenReturn(javaCount);
            when(submissions.countSolvedProblemsByUserAndPeriod(any(), any(), any())).thenReturn(javaCount);
        }

        /** 오답만 있는 학생: 제출은 있으나 AC가 없어 언어·난이도(푼 문제) 집계는 비어 있다. */
        void onlyWrong(long submissionCount) {
            when(submissions.countSubmissionsByUserAndPeriod(any(), any(), any())).thenReturn(submissionCount);
        }

        private SubmissionRepository.LanguageCount mockLanguageCount(long count) {
            SubmissionRepository.LanguageCount row = mock(SubmissionRepository.LanguageCount.class);
            when(row.getLanguage()).thenReturn(com.cocky.cockyserver.domain.problem.entity.Language.JAVA);
            when(row.getCount()).thenReturn(count);
            return row;
        }
    }

    @Test
    void 풀이_기록이_없으면_AI를_부르지_않고_통계만_반환한다() {
        Fixture f = new Fixture(this);

        var result = f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);

        assertThat(result.feedback()).isNull();
        assertThat(result.period()).isEqualTo(FeedbackPeriod.WEEKLY);
        verify(f.provider, never()).summarize(any(), any(), any());
    }

    @Test
    void 오답만_있는_학생도_AI_총평을_받고_제출_수와_푼_문제_수가_구분되어_전달된다() {
        Fixture f = new Fixture(this);
        when(f.provider.summarize(any(), any(), any())).thenReturn(aiFeedback(FeedbackPeriod.WEEKLY));
        f.onlyWrong(3);

        var result = f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);

        assertThat(result.feedback()).isNotNull();
        assertThat(result.stats().languageCounts()).isEmpty();
        assertThat(result.stats().difficultyCounts()).isEmpty();
        assertThat(result.stats().submissionCount()).isEqualTo(3);
        assertThat(result.stats().solvedCount()).isZero();
        verify(f.provider).summarize(any(), any(), any());
    }

    @Test
    void 같은_사용자_기간이면_통계가_바뀌어도_캐시를_재사용하고_다른_사용자는_다시_호출한다() {
        Fixture f = new Fixture(this);
        when(f.provider.summarize(any(), any(), any())).thenReturn(aiFeedback(FeedbackPeriod.WEEKLY));
        f.solved(1);

        f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);
        var second = f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);
        assertThat(second.feedback().summary()).isEqualTo("총평");
        verify(f.provider, times(1)).summarize(any(), any(), any());

        f.solved(2); // 새 제출로 통계가 바뀌어도 30분 안에는 총평을 재사용한다(통계 숫자는 실시간)
        var third = f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);
        assertThat(third.stats().languageCounts()).containsEntry(com.cocky.cockyserver.ai.dto.Language.JAVA, 2);
        f.service.getPeriodicFeedbackWithStats(2L, FeedbackPeriod.WEEKLY, ContentLang.KO); // 다른 사용자는 별도
        verify(f.provider, times(2)).summarize(any(), any(), any());
    }

    @Test
    void AI가_실패하면_통계는_그대로_총평만_null이고_실패는_캐시하지_않는다() {
        Fixture f = new Fixture(this);
        when(f.provider.summarize(any(), any(), any()))
                .thenThrow(new com.cocky.cockyserver.ai.port.PeriodFeedbackFailedException("boom", null))
                .thenReturn(aiFeedback(FeedbackPeriod.WEEKLY));
        f.solved(1);

        var failed = f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);
        assertThat(failed.feedback()).isNull();
        assertThat(failed.stats().languageCounts()).containsEntry(
                com.cocky.cockyserver.ai.dto.Language.JAVA, 1);

        var retried = f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);
        assertThat(retried.feedback()).isNotNull();
        verify(f.provider, times(2)).summarize(any(), any(), any());
    }

    @Test
    void 캐시는_크기_제한을_넘으면_오래된_항목부터_버린다() {
        PeriodFeedbackCache cache = new PeriodFeedbackCache(2);
        var fb = aiFeedback(FeedbackPeriod.ROUND);
        cache.put(new PeriodFeedbackCache.Key(1L, FeedbackPeriod.ROUND, ContentLang.KO), fb);
        cache.put(new PeriodFeedbackCache.Key(2L, FeedbackPeriod.ROUND, ContentLang.KO), fb);
        cache.put(new PeriodFeedbackCache.Key(3L, FeedbackPeriod.ROUND, ContentLang.KO), fb);

        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.get(new PeriodFeedbackCache.Key(1L, FeedbackPeriod.ROUND, ContentLang.KO))).isNull();
    }

    @Test
    void 캐시_항목은_30분이_지나면_만료된다() {
        long[] now = {0L};
        PeriodFeedbackCache cache = new PeriodFeedbackCache(10, 30 * 60 * 1000L, () -> now[0]);
        var key = new PeriodFeedbackCache.Key(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);
        cache.put(key, aiFeedback(FeedbackPeriod.WEEKLY));

        now[0] = 29 * 60 * 1000L;
        assertThat(cache.get(key)).isNotNull();
        now[0] = 30 * 60 * 1000L;
        assertThat(cache.get(key)).isNull();
    }

    @Test
    void 한국어와_일본어_총평은_따로_만들고_따로_캐시한다() {
        Fixture f = new Fixture(this);
        when(f.provider.summarize(any(), any(), any())).thenReturn(aiFeedback(FeedbackPeriod.WEEKLY));
        f.solved(1);

        for (int i = 0; i < 2; i++) {
            f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.KO);
            f.service.getPeriodicFeedbackWithStats(1L, FeedbackPeriod.WEEKLY, ContentLang.JA);
        }

        verify(f.provider, times(1)).summarize(any(), any(), eq(ContentLang.KO));
        verify(f.provider, times(1)).summarize(any(), any(), eq(ContentLang.JA));
    }
}
