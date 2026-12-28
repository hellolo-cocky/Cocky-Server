package com.cocky.cockyserver.domain.problem.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cocky.cockyserver.domain.problem.dto.ProblemDetailResponse;
import com.cocky.cockyserver.domain.problem.dto.ProblemListItemResponse;
import com.cocky.cockyserver.global.dto.PageResponse;
import com.cocky.cockyserver.domain.problem.dto.ProblemSort;
import com.cocky.cockyserver.domain.problem.dto.RoundProblemsResponse;
import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.problem.exception.ProblemNotFoundException;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.round.service.RoundService;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.ProblemSubmissionStats;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.ProblemSubmissionStatsRow;
import com.cocky.cockyserver.domain.submission.judge.JudgeLimits;
import com.cocky.cockyserver.domain.submission.judge.JudgeService;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ProblemServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 7, 15, 12, 0);

    @Mock
    private ProblemRepository problemRepository;

    @Mock
    private RoundService roundService;

    @Mock
    private SubmissionRepository submissionRepository;

    private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    @Mock
    private JudgeService judgeService;

    private ProblemService service() {
        return new ProblemService(problemRepository, submissionRepository, roundService, clock, judgeService);
    }

    private record Stats(Long getSubmissionCount, Long getAcceptedUserCount, Long getAttemptedUserCount)
            implements ProblemSubmissionStats {
    }

    private Round round() {
        return new Round(new Topic("배열", 1),
                LocalDate.of(2026, 7, 8), LocalDateTime.of(2026, 7, 8, 0, 0), LocalDateTime.of(2026, 7, 9, 0, 0));
    }

    private record StatsRow(Long getProblemId, Long getSubmissionCount, Long getAcceptedUserCount,
                            Long getAttemptedUserCount) implements ProblemSubmissionStatsRow {
    }

    private Problem problemWithId(Round round, long id, String title) {
        Problem problem = new Problem(round, title, "내용", Language.PYTHON, Difficulty.EASY, false);
        ReflectionTestUtils.setField(problem, "id", id);
        return problem;
    }

    private List<Long> ids(PageResponse<ProblemListItemResponse> response) {
        return response.content().stream().map(item -> item.problemId()).toList();
    }

    private Problem problem(Round round) {
        return new Problem(round, "두 수의 합", "두 정수를 더해 출력하시오.", Language.PYTHON, Difficulty.HARD, false);
    }

    @Test
    void currentRoundProblemsIncludeDifficulty() {
        ProblemService service = service();
        Round round = round();
        Problem problem = problem(round);
        when(roundService.getCurrentActiveRound()).thenReturn(round);
        when(problemRepository.findByRoundIdOrderByIdAsc(round.getId())).thenReturn(List.of(problem));

        RoundProblemsResponse response = service.getCurrentRoundProblems(ContentLang.KO);

        assertEquals(Difficulty.HARD, response.problems().get(0).difficulty());
    }

    @Test
    void problemDetailIncludesDifficulty() {
        ProblemService service = service();
        Problem problem = problem(round());
        when(problemRepository.findOpenById(anyLong(), eq(NOW))).thenReturn(Optional.of(problem));
        when(submissionRepository.aggregateStatsByProblemId(any())).thenReturn(new Stats(0L, 0L, 0L));
        when(judgeService.defaultLimits()).thenReturn(new JudgeLimits(2000L, 131072));

        ProblemDetailResponse response = service.getProblemDetail(1L, ContentLang.KO);

        assertEquals(Difficulty.HARD, response.difficulty());
    }

    @Test
    void 상세에_통계와_전역_실행_제한을_담는다() {
        ProblemService service = service();
        when(problemRepository.findOpenById(anyLong(), eq(NOW))).thenReturn(Optional.of(problem(round())));
        when(submissionRepository.aggregateStatsByProblemId(any())).thenReturn(new Stats(7L, 1L, 3L));
        when(judgeService.defaultLimits()).thenReturn(new JudgeLimits(2000L, 131072));

        ProblemDetailResponse response = service.getProblemDetail(1L, ContentLang.KO);

        assertEquals(7L, response.submissionCount());
        assertEquals(1L, response.acceptedUserCount());
        assertEquals(3L, response.attemptedUserCount());
        assertEquals(new BigDecimal("33.3"), response.acceptanceRate());   // 1/3 → 33.3%
        assertEquals(2000L, response.timeLimitMs());
        assertEquals(128, response.memoryLimitMb());                       // 131072KB → 128MB (서비스에서 변환)
    }

    @Test
    void 시도자가_0명이면_정답률은_null이다() {
        ProblemService service = service();
        when(problemRepository.findOpenById(anyLong(), eq(NOW))).thenReturn(Optional.of(problem(round())));
        when(submissionRepository.aggregateStatsByProblemId(any())).thenReturn(new Stats(0L, 0L, 0L));
        when(judgeService.defaultLimits()).thenReturn(new JudgeLimits(2000L, 131072));

        ProblemDetailResponse response = service.getProblemDetail(1L, ContentLang.KO);

        assertEquals(0L, response.submissionCount());
        assertNull(response.acceptanceRate());
    }

    @Test
    void 공개_전_문제_상세_조회시_404() {
        ProblemService service = service();
        when(problemRepository.findOpenById(1L, NOW)).thenReturn(Optional.empty());

        assertThrows(ProblemNotFoundException.class, () -> service.getProblemDetail(1L, ContentLang.KO));
    }

    @Test
    void popularSortUsesInMemorySortInsteadOfLatestQuery() {
        ProblemService service = service();
        Problem problem = problem(round());
        when(problemRepository.searchOpenAll(eq(NOW), isNull(), isNull(), isNull()))
                .thenReturn(List.of(problem));

        PageResponse<ProblemListItemResponse> response = service.getProblems(null, null, null, ProblemSort.POPULAR, 0, 20, ContentLang.KO);

        assertEquals(1, response.content().size());
        verify(problemRepository, never())
                .searchOpenOrderByDifficulty(any(), any(), any(), any(), any());
    }

    @Test
    void difficultySortRoutesToDifficultyQuery() {
        ProblemService service = service();
        Problem problem = problem(round());
        Page<Problem> page = new PageImpl<>(List.of(problem));
        when(problemRepository.searchOpenOrderByDifficulty(
                eq(NOW), eq(Language.PYTHON), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(page);

        PageResponse<ProblemListItemResponse> response = service.getProblems(Language.PYTHON, null, null, ProblemSort.DIFFICULTY, 0, 20, ContentLang.KO);

        assertEquals(1, response.content().size());
        verify(problemRepository, never())
                .searchOpenOrderByLatest(any(), any(), any(), any(), any());
    }

    // ── 정답률 정렬 ──────────────────────────────────────────────────────────────

    /** 최신순 입력: 1(정답률 50.0), 2(제출 0건), 3(100.0), 4(33.3), 5(제출 0건). */
    private void stubAccuracyFixture() {
        Round round = round();
        when(problemRepository.searchOpenAll(eq(NOW), isNull(), isNull(), isNull())).thenReturn(List.of(
                problemWithId(round, 1, "a"), problemWithId(round, 2, "b"), problemWithId(round, 3, "c"),
                problemWithId(round, 4, "d"), problemWithId(round, 5, "e")));
        when(submissionRepository.aggregateStatsByProblemIds(any())).thenReturn(List.of(
                new StatsRow(1L, 9L, 1L, 2L),     // 1/2 → 50.0
                new StatsRow(3L, 3L, 3L, 3L),     // 3/3 → 100.0
                new StatsRow(4L, 5L, 1L, 3L)));   // 1/3 → 33.3
    }

    @Test
    void 정답률_오름차순은_제출0건을_맨_뒤로_보낸다() {
        stubAccuracyFixture();

        PageResponse<ProblemListItemResponse> response = service().getProblems(null, null, null, ProblemSort.ACCURACY_ASC, 0, 20, ContentLang.KO);

        assertEquals(List.of(4L, 1L, 3L, 2L, 5L), ids(response));   // 33.3, 50.0, 100.0, (0건 최신순)
    }

    @Test
    void 정답률_내림차순도_제출0건은_맨_뒤다() {
        stubAccuracyFixture();

        PageResponse<ProblemListItemResponse> response = service().getProblems(null, null, null, ProblemSort.ACCURACY_DESC, 0, 20, ContentLang.KO);

        assertEquals(List.of(3L, 1L, 4L, 2L, 5L), ids(response));   // 100.0, 50.0, 33.3, (0건 최신순)
    }

    @Test
    void 정답률_정렬은_페이징을_메모리에서_처리한다() {
        stubAccuracyFixture();

        PageResponse<ProblemListItemResponse> page1 = service().getProblems(null, null, null, ProblemSort.ACCURACY_DESC, 1, 2, ContentLang.KO);

        assertEquals(List.of(4L, 2L), ids(page1));
        assertEquals(1, page1.page());
        assertEquals(3, page1.totalPages());
    }

    @Test
    void 정답률_정렬은_배치_집계_한_번만_쓰고_문제별_조회를_하지_않는다() {
        stubAccuracyFixture();

        service().getProblems(null, null, null, ProblemSort.ACCURACY_ASC, 0, 20, ContentLang.KO);

        verify(submissionRepository, times(1)).aggregateStatsByProblemIds(any());
        verify(submissionRepository, never()).aggregateStatsByProblemId(any());
        verify(problemRepository, never()).searchOpenOrderByLatest(any(), any(), any(), any(), any());
    }

    @Test
    void 정답률_정렬_결과가_없으면_집계를_부르지_않고_빈_페이지다() {
        when(problemRepository.searchOpenAll(eq(NOW), isNull(), isNull(), isNull())).thenReturn(List.of());

        PageResponse<ProblemListItemResponse> response = service().getProblems(null, null, null, ProblemSort.ACCURACY_ASC, 0, 20, ContentLang.KO);

        assertTrue(response.content().isEmpty());
        verify(submissionRepository, never()).aggregateStatsByProblemIds(any());
    }

    // ── 목록 항목의 제출 수·정답률 ───────────────────────────────────────────────

    @Test
    void 목록_항목에_상세와_같은_이름의_제출수와_정답률이_들어간다() {
        Round round = round();
        when(problemRepository.searchOpenOrderByLatest(eq(NOW), isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(
                        problemWithId(round, 1, "a"), problemWithId(round, 2, "b"))));
        when(submissionRepository.aggregateStatsByProblemIds(any())).thenReturn(List.of(
                new StatsRow(1L, 7L, 1L, 3L)));   // 2번 문제는 제출 0건이라 행이 없다

        PageResponse<ProblemListItemResponse> response = service().getProblems(null, null, null, ProblemSort.LATEST, 0, 20, ContentLang.KO);

        assertEquals(7L, response.content().get(0).submissionCount());
        assertEquals(new BigDecimal("33.3"), response.content().get(0).acceptanceRate());
        assertEquals(0L, response.content().get(1).submissionCount());
        assertNull(response.content().get(1).acceptanceRate());
        verify(submissionRepository, times(1)).aggregateStatsByProblemIds(any());   // 문제마다 쿼리 금지(N+1)
        verify(submissionRepository, never()).aggregateStatsByProblemId(any());
    }

    @Test
    void 난이도_정렬_목록에도_제출수와_정답률이_들어간다() {
        Round round = round();
        when(problemRepository.searchOpenOrderByDifficulty(
                eq(NOW), isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(problemWithId(round, 1, "a"))));
        when(submissionRepository.aggregateStatsByProblemIds(any())).thenReturn(List.of(
                new StatsRow(1L, 4L, 2L, 4L)));   // 2/4 → 50.0

        PageResponse<ProblemListItemResponse> response = service().getProblems(null, null, null, ProblemSort.DIFFICULTY, 0, 20, ContentLang.KO);

        assertEquals(4L, response.content().get(0).submissionCount());
        assertEquals(new BigDecimal("50.0"), response.content().get(0).acceptanceRate());
    }

    @Test
    void 정답률_정렬_목록은_정렬에_쓴_집계를_재사용해_응답_필드를_채운다() {
        stubAccuracyFixture();

        PageResponse<ProblemListItemResponse> response = service().getProblems(null, null, null, ProblemSort.ACCURACY_DESC, 0, 3, ContentLang.KO);

        assertEquals(List.of(3L, 1L, 4L), ids(response));
        assertEquals(new BigDecimal("100.0"), response.content().get(0).acceptanceRate());
        assertEquals(3L, response.content().get(0).submissionCount());
        assertEquals(new BigDecimal("33.3"), response.content().get(2).acceptanceRate());
        verify(submissionRepository, times(1)).aggregateStatsByProblemIds(any());   // 추가 집계 없음
    }

    // ── 회차 문제의 제출 수·정답률 ───────────────────────────────────────────────

    @Test
    void 회차_문제에_상세와_같은_이름의_제출수와_정답률이_들어간다() {
        Round round = round();
        when(roundService.getCurrentActiveRound()).thenReturn(round);
        when(problemRepository.findByRoundIdOrderByIdAsc(round.getId())).thenReturn(List.of(
                problemWithId(round, 1, "a"), problemWithId(round, 2, "b"), problemWithId(round, 3, "c")));
        when(submissionRepository.aggregateStatsByProblemIds(any())).thenReturn(List.of(
                new StatsRow(1L, 7L, 1L, 3L)));   // 2·3번 문제는 제출 0건이라 행이 없다

        RoundProblemsResponse response = service().getCurrentRoundProblems(ContentLang.KO);

        assertEquals(7L, response.problems().get(0).submissionCount());
        assertEquals(new BigDecimal("33.3"), response.problems().get(0).acceptanceRate());
        assertEquals(0L, response.problems().get(1).submissionCount());
        assertNull(response.problems().get(1).acceptanceRate());
        assertNull(response.problems().get(2).acceptanceRate());
        verify(submissionRepository, times(1)).aggregateStatsByProblemIds(any());   // 문제마다 쿼리 금지(N+1)
        verify(submissionRepository, never()).aggregateStatsByProblemId(any());
    }
}
