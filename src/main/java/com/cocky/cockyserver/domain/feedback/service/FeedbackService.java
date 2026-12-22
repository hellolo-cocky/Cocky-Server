package com.cocky.cockyserver.domain.feedback.service;

import com.cocky.cockyserver.ai.dto.Difficulty;
import com.cocky.cockyserver.ai.dto.Language;
import com.cocky.cockyserver.ai.dto.Period;
import com.cocky.cockyserver.ai.dto.PeriodFeedback;
import com.cocky.cockyserver.ai.dto.PeriodStats;
import com.cocky.cockyserver.ai.port.PeriodFeedbackFailedException;
import com.cocky.cockyserver.ai.port.PeriodFeedbackProvider;
import com.cocky.cockyserver.domain.feedback.FeedbackPeriod;
import com.cocky.cockyserver.domain.feedback.dto.PeriodFeedbackResult;
import com.cocky.cockyserver.domain.round.TopicRotationPolicy;
import com.cocky.cockyserver.domain.round.repository.RoundRepository;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.topic.repository.TopicRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 기간(회차/주간/월간) 총평 진입점. 통계는 여기서 DB로 집계해 {@link PeriodStats}로 채운 뒤
 * {@link PeriodFeedbackProvider}(ai.port)에만 넘긴다 — ai.service/ai.demo 구현체는 AiConfig가
 * 빈으로 무엇을 주입했는지에 따라 갈리므로 이 클래스는 절대 알 필요가 없다.
 *
 * <p>채점 아키텍처와 마찬가지로 AI 모듈도 포트 인터페이스 뒤로 숨기는 원칙이 있다
 * (채점 엔진이 JudgeService 뒤에 있는 것과 같은 취지). {@link PeriodFeedbackProvider#summarize}가 실패하면
 * {@link com.cocky.cockyserver.ai.port.PeriodFeedbackFailedException}만 나간다(단계 2) —
 * 즉시 피드백의 {@link com.cocky.cockyserver.ai.port.InstantFeedbackFailedException}과 같은
 * 패턴이지만, 재시도 루프는 없다(단발 호출 실패 시 바로 던짐 — periodic은 호출 빈도가 낮아
 * 재시도 도입 여부는 별도 판단이 필요해 보류 중). 이 클래스는 그 예외를 캐치해 로그만 남기고
 * 통계는 그대로, 총평만 null로 응답한다({@link #getPeriodicFeedbackWithStats} 참고).
 * {@code GlobalExceptionHandler}의 503 매핑은 다른 경로가 던질 때를 위해 남겨 둔다.
 */
@Service
@RequiredArgsConstructor
public class FeedbackService {

    private static final Logger log = LoggerFactory.getLogger(FeedbackService.class);

    /** 사용자 수(약 200명) × 기간 3종 정도면 충분한 상한. 넘으면 가장 오래 안 쓴 항목부터 버린다. */
    private static final int SUMMARY_CACHE_MAX_ENTRIES = 1000;

    private final PeriodFeedbackCache summaryCache = new PeriodFeedbackCache(SUMMARY_CACHE_MAX_ENTRIES);

    /** 같은 (사용자, 기간) AI 총평 요청이 동시에 오면 한 번만 부르기 위한 진행 중 목록. */
    private final Map<PeriodFeedbackCache.Key, CompletableFuture<PeriodFeedback>> inFlight =
            new ConcurrentHashMap<>();

    private final SubmissionRepository submissionRepository;
    private final RoundRepository roundRepository;
    private final TopicRepository topicRepository;
    private final PeriodFeedbackProvider periodFeedbackProvider;
    private final Clock clock;

    /** {@link PeriodStats}를 집계해 AI 포트에 넘기고 총평을 받아온다. AI 총평이 없으면(기록 없음/AI 실패) null. */
    public PeriodFeedback getPeriodicFeedback(Long userId, FeedbackPeriod period) {
        return getPeriodicFeedbackWithStats(userId, period).feedback();
    }

    /**
     * {@link #getPeriodicFeedback}과 같은 일을 하되 집계에 쓴 {@link PeriodStats}도 함께 반환한다.
     * 컨트롤러가 응답에 languageStats/difficultyStats처럼 집계 원본까지 담아야 할 때 이 메서드를
     * 쓴다 — {@code aggregateStats}를 따로 한 번 더 부르면 집계 쿼리 3종이 두 번 도는 걸 피하기
     * 위함이다.
     *
     * <p>AI 총평 규칙: ① 제출 기록이 아예 없으면(제출 수 0) AI를 부르지 않고 총평 없이 통계만 반환한다.
     * 언어·난이도 통계는 AC 기준이라 오답만 있는 학생은 비어 있지만 제출은 있으므로 총평은 나온다.
     * ② userId+period+통계가 같으면 메모리 캐시를 재사용한다. ③ AI가 실패하면 로그만 남기고 통계는 그대로,
     * 총평만 null로 반환한다(503으로 올리지 않는다 — "내 기록" 통계가 AI 장애에 막히지 않게).
     */
    public PeriodFeedbackResult getPeriodicFeedbackWithStats(Long userId, FeedbackPeriod period) {
        PeriodStats stats = aggregateStats(userId, period);
        if (stats.submissionCount() == 0) {
            return new PeriodFeedbackResult(period, stats, null);
        }

        PeriodFeedbackCache.Key key = new PeriodFeedbackCache.Key(userId, period);
        try {
            return new PeriodFeedbackResult(period, stats, summarizeOnce(key, period, stats));
        } catch (PeriodFeedbackFailedException e) {
            log.warn("기간 AI 총평 생성 실패 — 통계만 반환한다. userId={}, period={}: {}", userId, period, e.getMessage(), e);
            return new PeriodFeedbackResult(period, stats, null);
        }
    }

    /** AI 총평 없이 DB 통계만(1초 안에 응답). 홈·학습노트가 통계를 먼저 그릴 때 쓴다. */
    public PeriodFeedbackResult getPeriodicStatsOnly(Long userId, FeedbackPeriod period) {
        return new PeriodFeedbackResult(period, aggregateStats(userId, period), null);
    }

    /**
     * 캐시(사용자·기간별 30분) → 진행 중인 같은 요청 합류 → AI 호출 순서. 같은 키로 동시에 여러 요청이
     * 오면 AI는 한 번만 부르고 나머지는 그 결과를 기다린다. 실패는 캐시하지 않는다.
     */
    private PeriodFeedback summarizeOnce(PeriodFeedbackCache.Key key, FeedbackPeriod period, PeriodStats stats) {
        PeriodFeedback cached = summaryCache.get(key);
        if (cached != null) {
            return cached;
        }
        CompletableFuture<PeriodFeedback> mine = new CompletableFuture<>();
        CompletableFuture<PeriodFeedback> running = inFlight.putIfAbsent(key, mine);
        if (running != null) {
            try {
                return running.join();
            } catch (CompletionException e) {
                if (e.getCause() instanceof PeriodFeedbackFailedException failed) {
                    throw failed;
                }
                throw e;
            }
        }
        try {
            PeriodFeedback feedback = periodFeedbackProvider.summarize(toAiPeriod(period), stats);
            summaryCache.put(key, feedback);
            mine.complete(feedback);
            return feedback;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(key, mine);
        }
    }

    /** {@link PeriodFeedbackProvider#summarize} 호출에 필요한 통계를 DB에서 집계한다. 언어·난이도는 AC로 푼 문제를 중복 없이 센다. */
    public PeriodStats aggregateStats(Long userId, FeedbackPeriod period) {
        LocalDateTime now = LocalDateTime.now(clock);
        Optional<PeriodWindow> window = resolveWindow(period, now);
        if (window.isEmpty()) {
            // ROUND인데 열린 회차도 마감된 회차도 하나도 없는 경우(서비스 극초반) — 빈 통계로 응답한다.
            return new PeriodStats(Map.of(), Map.of(), Map.of(), 0, 0, null);
        }

        LocalDateTime start = window.get().start();
        LocalDateTime end = window.get().end();

        Map<Language, Integer> languageCounts = new EnumMap<>(Language.class);
        // intValue(): 리포지토리 count 결과(Long)를 PeriodStats 레코드 타입(Integer)에 맞추는 정상 변환.
        submissionRepository.aggregateLanguageCountsByUserAndPeriod(userId, start, end)
                .forEach(row -> languageCounts.put(toAiLanguage(row.getLanguage()), row.getCount().intValue()));

        Map<Difficulty, Integer> difficultyCounts = new EnumMap<>(Difficulty.class);
        // intValue(): 위와 동일 — count(Long) → PeriodStats 필드 타입(Integer) 변환.
        submissionRepository.aggregateDifficultyCountsByUserAndPeriod(userId, start, end)
                .forEach(row -> difficultyCounts.put(toAiDifficulty(row.getDifficulty()), row.getCount().intValue()));

        Map<String, Integer> wrongTypeCounts = new LinkedHashMap<>();
        // intValue(): 위와 동일 — count(Long) → PeriodStats 필드 타입(Integer) 변환.
        submissionRepository.aggregateWrongVerdictCountsByUserAndPeriod(userId, start, end)
                .forEach(row -> wrongTypeCounts.put(row.getVerdict().name(), row.getCount().intValue()));

        int submissionCount = Math.toIntExact(
                submissionRepository.countSubmissionsByUserAndPeriod(userId, start, end));
        int solvedCount = Math.toIntExact(
                submissionRepository.countSolvedProblemsByUserAndPeriod(userId, start, end));

        String nextTopic = resolveNextTopic(period, now);

        return new PeriodStats(languageCounts, difficultyCounts, wrongTypeCounts,
                submissionCount, solvedCount, nextTopic);
    }

    /**
     * 기간별 시작/종료 시각. "내 기록"이 풀고 있는 지금 기간을 보여주도록 진행 중인 기간을 포함한다 —
     * 예전에는 마감된 기간만 잡아서 이번 주에 문제를 풀어도 언어·난이도 통계가 전부 0으로 나왔다.
     *
     * <ul>
     *   <li>ROUND: 지금 열려 있는 회차(open~close). 열린 회차가 없으면 가장 최근에 마감된 회차.
     *   <li>WEEKLY: 이번 주 월~토(일요일 호출이면 방금 끝난 그 주). 요일에 무관하게 항상 미래를 포함하지 않는
     *       이번 주 구간이다(예전 버그: 랭킹 배치처럼 now-6일/now-1일로 빼면 수요일 호출 시 미래가 섞였다).
     *   <li>MONTHLY: 이번 달 1일~말일. 랭킹 MONTHLY 배치가 쓰는 round_date 기준 달 경계와 같다.
     * </ul>
     * 끝 시각은 모두 배타(다음 날/다음 달 00:00)다. 집계 쿼리가 submittedAt &lt; end 로 비교한다.
     */
    private Optional<PeriodWindow> resolveWindow(FeedbackPeriod period, LocalDateTime now) {
        return switch (period) {
            case ROUND -> roundRepository.findByActiveTrueAndOpenAtLessThanEqualAndCloseAtAfter(now, now)
                    .or(() -> roundRepository.findTopClosedRoundWithProblems(now))
                    .map(r -> new PeriodWindow(r.getOpenAt(), r.getCloseAt()));
            case WEEKLY -> {
                LocalDate today = now.toLocalDate();
                LocalDate monday = today.getDayOfWeek() == DayOfWeek.SUNDAY
                        ? today.minusDays(6)
                        : today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield Optional.of(new PeriodWindow(monday.atStartOfDay(), monday.plusDays(6).atStartOfDay()));
            }
            case MONTHLY -> {
                LocalDate firstDay = now.toLocalDate().withDayOfMonth(1);
                yield Optional.of(new PeriodWindow(firstDay.atStartOfDay(), firstDay.plusMonths(1).atStartOfDay()));
            }
        };
    }

    /**
     * 예습 추천 주제 = 다음 주 월요일 회차의 주제. 주제는 회차(매일)마다 한 칸씩 돌므로
     * "오늘(또는 가장 최근 회차)의 순번 + 토요일까지 남은 회차 수 + 1"칸 뒤다(8 다음은 1).
     * 일요일은 회차가 없어 가장 최근(토요일) 회차 기준 한 칸 뒤가 월요일이다.
     * ROUND는 예습 추천이 없어 null로 비워 조회를 생략한다.
     *
     * <p>예전에는 "마지막으로 마감된 회차의 다음 순번"이라 오늘 이미 열린 주제를 추천했다.
     */
    private String resolveNextTopic(FeedbackPeriod period, LocalDateTime now) {
        if (period == FeedbackPeriod.ROUND) {
            return null;
        }
        LocalDate today = now.toLocalDate();
        int remainingRounds = today.getDayOfWeek() == DayOfWeek.SUNDAY
                ? 0
                : DayOfWeek.SATURDAY.getValue() - today.getDayOfWeek().getValue();
        // 오늘 포함 가장 최근 회차(topic은 fetch join으로 같이 읽는다 — 트랜잭션 밖에서 lazy 접근 금지).
        return roundRepository.findTopRoundWithProblemsBefore(today.plusDays(1))
                .map(latest -> {
                    int order = latest.getTopic().getTopicOrder();
                    for (int i = 0; i < remainingRounds + 1; i++) {
                        order = TopicRotationPolicy.next(order);
                    }
                    return order;
                })
                .flatMap(topicRepository::findByTopicOrder)
                .map(Topic::getName)
                .orElse(null);
    }

    /**
     * FeedbackPeriod(API 값) → ai.dto.Period(AI 모듈 계약) 변환. AI 호출 직전에만 쓴다.
     * {@link #toAiLanguage}와 같은 이유로 switch 명시 매핑 — 어느 한쪽에 값이 추가되면(default 없음)
     * 여기서 컴파일 에러로 드러나고, 매핑 누락은 {@code FeedbackPeriodMappingTest}가 잡는다.
     */
    static Period toAiPeriod(FeedbackPeriod period) {
        return switch (period) {
            case ROUND -> Period.ROUND;
            case WEEKLY -> Period.WEEKLY;
            case MONTHLY -> Period.MONTHLY;
        };
    }

    /**
     * domain.problem.entity.Language → ai.dto.Language(AI 모듈 계약) 변환.
     * 두 enum은 의도적으로 분리된 타입이라 통합하지 않는다 — {@code valueOf(name())} 대신 switch로
     * 명시 매핑해서, 도메인에 새 언어가 추가돼도(default 없음) 여기서 컴파일 에러로 바로 드러나게 한다.
     */
    private static Language toAiLanguage(com.cocky.cockyserver.domain.problem.entity.Language domainLanguage) {
        return switch (domainLanguage) {
            case PYTHON -> Language.PYTHON;
            case C -> Language.C;
            case JAVA -> Language.JAVA;
        };
    }

    /** {@link #toAiLanguage}와 같은 이유로 switch 명시 매핑 — domain.problem.entity.Difficulty → ai.dto.Difficulty. */
    private static Difficulty toAiDifficulty(com.cocky.cockyserver.domain.problem.entity.Difficulty domainDifficulty) {
        return switch (domainDifficulty) {
            case EASY -> Difficulty.EASY;
            case NORMAL -> Difficulty.NORMAL;
            case HARD -> Difficulty.HARD;
        };
    }

    private record PeriodWindow(LocalDateTime start, LocalDateTime end) {
    }
}
