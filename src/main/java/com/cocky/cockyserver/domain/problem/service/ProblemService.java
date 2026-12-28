package com.cocky.cockyserver.domain.problem.service;

import com.cocky.cockyserver.domain.problem.dto.ProblemDetailResponse;
import com.cocky.cockyserver.domain.problem.dto.ProblemListItemResponse;
import com.cocky.cockyserver.global.dto.PageResponse;
import com.cocky.cockyserver.domain.problem.dto.ProblemSort;
import com.cocky.cockyserver.domain.problem.dto.ProblemSummaryResponse;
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
import java.time.Clock;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProblemService {

    private static final int KB_PER_MB = 1024;

    /** 제출이 0건인 문제는 배치 집계에 행이 없으므로 전부 0으로 취급한다. */
    private static final ProblemSubmissionStats NO_SUBMISSIONS = new ProblemSubmissionStats() {
        @Override
        public Long getSubmissionCount() {
            return 0L;
        }

        @Override
        public Long getAcceptedUserCount() {
            return 0L;
        }

        @Override
        public Long getAttemptedUserCount() {
            return 0L;
        }
    };

    private final ProblemRepository problemRepository;
    private final SubmissionRepository submissionRepository;
    private final RoundService roundService;
    private final Clock clock;
    /** problem별 시간·메모리 제한 컬럼이 없어 채점 엔진의 기본 제한을 응답에 그대로 쓴다. */
    private final JudgeService judgeService;

    @Transactional(readOnly = true)
    public RoundProblemsResponse getCurrentRoundProblems(ContentLang lang) {
        Round round = roundService.getCurrentActiveRound();
        List<Problem> roundProblems = problemRepository.findByRoundIdOrderByIdAsc(round.getId());
        Map<Long, ProblemSubmissionStats> stats = statsByProblemId(roundProblems);
        List<ProblemSummaryResponse> problems = roundProblems.stream()
                .map(problem -> ProblemSummaryResponse.of(problem,
                        stats.getOrDefault(problem.getId(), NO_SUBMISSIONS), lang))
                .toList();
        return new RoundProblemsResponse(round.getId(), problems);
    }

    @Transactional(readOnly = true)
    public ProblemDetailResponse getProblemDetail(Long problemId, ContentLang lang) {
        // 공개 전 회차 문제도 존재하지 않는 문제와 같은 404(같은 메시지)로 응답해 존재 여부를 노출하지 않는다.
        Problem problem = problemRepository
                .findOpenById(problemId, LocalDateTime.now(clock))
                .orElseThrow(() -> new ProblemNotFoundException("존재하지 않는 문제입니다. problemId=" + problemId));
        JudgeLimits limits = judgeService.defaultLimits();
        return ProblemDetailResponse.of(problem,
                submissionRepository.aggregateStatsByProblemId(problem.getId()),
                limits.timeLimitMs(),
                limits.memoryLimitKb() / KB_PER_MB,
                lang);
    }

    /**
     * POPULAR는 인기 집계 데이터가 아직 없어 LATEST와 동일하게 최신순으로 폴백한다.
     * ACCURACY_ASC/DESC는 상세와 같은 정답률(유저 기준, 소수 1자리)로 정렬하고 제출 0건(null)은 맨 뒤로 보낸다.
     */
    @Transactional(readOnly = true)
    public PageResponse<ProblemListItemResponse> getProblems(Language language, Difficulty difficulty, String keyword,
                                            ProblemSort sort, int page, int size,
                                            ContentLang lang) {
        LocalDateTime now = LocalDateTime.now(clock);
        // 게시판 검색과 같이 앞뒤 공백을 지우고, 비었으면 검색어 없음으로 본다.
        keyword = (keyword == null || keyword.isBlank()) ? null : keyword.strip();
        // page<0, size<=0이면 PageRequest가 예외를 던져 500이 났다 — 게시판처럼 범위를 맞추고 size는 최대 100.
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<Problem> problems;
        Map<Long, ProblemSubmissionStats> stats;
        if (sort == ProblemSort.ACCURACY_ASC || sort == ProblemSort.ACCURACY_DESC || sort == ProblemSort.POPULAR) {
            // 정렬하려고 이미 전체를 집계했으므로 그 결과를 응답 필드에도 재사용한다(추가 쿼리 없음).
            AccuracySorted sorted = searchOrderByAccuracy(now, language, difficulty, keyword, sort, pageable);
            problems = sorted.page();
            stats = sorted.stats();
        } else {
            problems = sort == ProblemSort.DIFFICULTY
                    ? problemRepository.searchOpenOrderByDifficulty(now, language, difficulty, keyword, pageable)
                    : problemRepository.searchOpenOrderByLatest(now, language, difficulty, keyword, pageable);
            stats = statsByProblemId(problems.getContent());
        }
        return PageResponse.from(problems.map(
                problem -> ProblemListItemResponse.of(problem,
                        stats.getOrDefault(problem.getId(), NO_SUBMISSIONS), lang)));
    }

    /** 정답률 정렬 결과 한 페이지와, 정렬에 쓴 전체 문제의 집계(응답 필드 재사용용). */
    private record AccuracySorted(Page<Problem> page, Map<Long, ProblemSubmissionStats> stats) {
    }

    /** 필터에 맞는 문제 전부 + 배치 집계 1회(N+1 없음) → 메모리 정렬·페이징. 같은 정답률은 최신순을 유지한다(안정 정렬). */
    private AccuracySorted searchOrderByAccuracy(LocalDateTime now, Language language, Difficulty difficulty,
                                                 String keyword, ProblemSort sort, Pageable pageable) {
        List<Problem> all = problemRepository.searchOpenAll(now, language, difficulty, keyword);
        Map<Long, ProblemSubmissionStats> stats = statsByProblemId(all);
        Map<Long, BigDecimal> rates = new HashMap<>();
        for (Problem problem : all) {
            ProblemSubmissionStats s = stats.getOrDefault(problem.getId(), NO_SUBMISSIONS);
            rates.put(problem.getId(),
                    ProblemDetailResponse.acceptanceRate(s.getAcceptedUserCount(), s.getAttemptedUserCount()));
        }
        Comparator<BigDecimal> rateOrder = sort == ProblemSort.ACCURACY_ASC
                ? Comparator.naturalOrder() : Comparator.reverseOrder();
        // POPULAR: 제출 수 많은 순(제출 0건은 맨 뒤). 같은 값은 최신순을 유지한다(안정 정렬).
        Comparator<Problem> order = sort == ProblemSort.POPULAR
                ? Comparator.comparing((Problem problem) ->
                        stats.getOrDefault(problem.getId(), NO_SUBMISSIONS).getSubmissionCount()).reversed()
                : Comparator.comparing(problem -> rates.get(problem.getId()), Comparator.nullsLast(rateOrder));
        List<Problem> sorted = all.stream().sorted(order).toList();
        int from = (int) Math.min(pageable.getOffset(), sorted.size());
        int to = Math.min(from + pageable.getPageSize(), sorted.size());
        return new AccuracySorted(new PageImpl<>(sorted.subList(from, to), pageable, sorted.size()), stats);
    }

    /** 문제 목록의 통계를 한 번에 집계한다. 제출이 없는 문제는 map에 없다. */
    private Map<Long, ProblemSubmissionStats> statsByProblemId(List<Problem> problems) {
        if (problems.isEmpty()) {
            return Map.of();
        }
        Map<Long, ProblemSubmissionStats> result = new HashMap<>();
        for (ProblemSubmissionStatsRow row : submissionRepository.aggregateStatsByProblemIds(
                problems.stream().map(Problem::getId).toList())) {
            result.put(row.getProblemId(), row);
        }
        return result;
    }
}
