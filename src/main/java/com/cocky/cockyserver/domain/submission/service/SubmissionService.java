package com.cocky.cockyserver.domain.submission.service;

import com.cocky.cockyserver.ai.dto.FeedbackItem;
import com.cocky.cockyserver.ai.dto.InstantFeedback;
import com.cocky.cockyserver.ai.port.InstantFeedbackFailedException;
import com.cocky.cockyserver.ai.port.InstantFeedbackProvider;
import com.cocky.cockyserver.ai.port.TranslationFailedException;
import com.cocky.cockyserver.ai.port.Translator;
import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.run.exception.RunRateLimitExceededException;
import com.cocky.cockyserver.domain.run.service.RunRateLimiter;
import com.cocky.cockyserver.domain.problem.entity.TestCase;
import com.cocky.cockyserver.domain.problem.exception.ProblemNotFoundException;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import com.cocky.cockyserver.domain.problem.repository.TestCaseRepository;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.submission.dto.BestScoreResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionDetailResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionFeedbackResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionRequest;
import com.cocky.cockyserver.domain.submission.dto.SubmissionResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionSummaryResponse;
import com.cocky.cockyserver.domain.submission.dto.WrongNoteResponse;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.submission.exception.InvalidSubmissionPeriodException;
import com.cocky.cockyserver.domain.submission.exception.LanguageMismatchException;
import com.cocky.cockyserver.domain.submission.exception.RoundClosedException;
import com.cocky.cockyserver.domain.submission.exception.SubmissionNotFoundException;
import com.cocky.cockyserver.domain.submission.exception.TestCaseNotConfiguredException;
import com.cocky.cockyserver.domain.submission.judge.JudgeRequest;
import com.cocky.cockyserver.domain.submission.judge.JudgeResult;
import com.cocky.cockyserver.domain.submission.judge.JudgeService;
import com.cocky.cockyserver.global.validation.InputSizeGuard;
import com.cocky.cockyserver.domain.submission.judge.TestCaseIO;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.DifficultyBestScore;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 동기 채점과 AI 즉시 피드백 호출은 모두 초 단위로 걸릴 수 있어
 * DB 트랜잭션 안에 두지 않는다 — 커넥션을 물고 외부 API를 기다리면 마감 직전 동시
 * 제출이 몰릴 때 커넥션 풀이 고갈된다. 그래서 검증/조회(짧은 읽기 트랜잭션) →
 * 채점(트랜잭션 밖) → AI 즉시 피드백(트랜잭션 밖) → is_latest 갱신·저장·
 * 피드백 반영(짧은 쓰기 트랜잭션) 순으로 쪼갠다.
 *
 * <p>같은 클래스의 메서드를 {@code @Transactional}로만 나누면 self-invocation 때문에
 * 프록시가 트랜잭션을 적용하지 못하므로, {@link TransactionTemplate}으로 명시적으로 경계를
 * 긋는다.
 */
@Service
public class SubmissionService {

    private static final Logger log = LoggerFactory.getLogger(SubmissionService.class);

    private static final int MAX_HISTORY_PAGE_SIZE = 100;

    private final ProblemRepository problemRepository;
    private final TestCaseRepository testCaseRepository;
    private final SubmissionRepository submissionRepository;
    private final UserRepository userRepository;
    private final JudgeService judgeService;
    private final InstantFeedbackProvider instantFeedbackProvider;
    private final Translator translator;
    private final Clock clock;
    private final RunRateLimiter rateLimiter;
    private final TransactionTemplate readOnlyTransaction;
    private final TransactionTemplate writeTransaction;
    /** 채점 중인 (userId:problemId). 같은 문제의 중복 제출(더블 클릭 등)을 막는다. 단일 인스턴스 인메모리. */
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    public SubmissionService(ProblemRepository problemRepository, TestCaseRepository testCaseRepository,
                             SubmissionRepository submissionRepository, UserRepository userRepository,
                             JudgeService judgeService, InstantFeedbackProvider instantFeedbackProvider,
                             Translator translator, Clock clock, PlatformTransactionManager transactionManager,
                             RunRateLimiter rateLimiter) {
        this.problemRepository = problemRepository;
        this.testCaseRepository = testCaseRepository;
        this.submissionRepository = submissionRepository;
        this.userRepository = userRepository;
        this.judgeService = judgeService;
        this.instantFeedbackProvider = instantFeedbackProvider;
        this.translator = translator;
        this.clock = clock;
        this.rateLimiter = rateLimiter;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
        this.writeTransaction = new TransactionTemplate(transactionManager);
    }

    public SubmissionResponse submit(Long userId, SubmissionRequest request) {
        // DB·채점 엔진을 건드리기 전에 막는다 — 60KB 초과 코드는 사용자 입력 오류(400)이지 채점 서버 오류(502)가 아니다.
        InputSizeGuard.requireWithinLimit("code", request.code(), InputSizeGuard.MAX_SUBMISSION_CODE_BYTES);
        // 제출 시각은 요청을 받은 시점으로 고정한다 — 채점·AI 호출이 자정을 넘겨도 그날 제출로 남는다.
        LocalDateTime submittedAt = LocalDateTime.now(clock);
        rateLimiter.checkSubmit(userId);
        String inFlightKey = userId + ":" + request.problemId();
        if (!inFlight.add(inFlightKey)) {
            throw new RunRateLimitExceededException("이 문제는 채점 중입니다. 결과가 나온 뒤 다시 제출해주세요.", 5);
        }
        try {
            Validated validated = readOnlyTransaction.execute(status -> validate(request));
            JudgeResult judgeResult = judgeService.judge(validated.judgeRequest());
            // 같은 코드를 다시 내면 이전 AI 점수·이유를 그대로 쓴다 — 점수가 흔들리지 않고 AI 호출도 아낀다.
            ReusedFeedback reused = readOnlyTransaction.execute(
                    status -> findReusableFeedback(userId, request, judgeResult));
            InstantFeedback feedback = reused != null ? null : evaluateFeedback(request, validated, judgeResult);
            return writeTransaction.execute(
                    status -> persist(userId, request, validated, judgeResult, feedback, reused, submittedAt));
        } finally {
            inFlight.remove(inFlightKey);
        }
    }

    /**
     * AI 즉시 피드백 호출. 채점과 같은 이유로 트랜잭션 밖에서 수행 —
     * 외부 API 대기 중 DB 커넥션을 물고 있지 않는다. 모듈 내부 재시도가
     * 소진되어 {@link InstantFeedbackFailedException}이 나면 null로 흡수하고
     * 채점 결과 저장 자체는 막지 않는다.
     */
    private InstantFeedback evaluateFeedback(SubmissionRequest request, Validated validated,
                                             JudgeResult judgeResult) {
        com.cocky.cockyserver.ai.dto.Submission aiSubmission = new com.cocky.cockyserver.ai.dto.Submission(
                com.cocky.cockyserver.ai.dto.Language.valueOf(request.language().name()),
                com.cocky.cockyserver.ai.dto.Difficulty.valueOf(validated.difficulty().name()),
                validated.problemStatement(),
                request.code(),
                judgeSummary(judgeResult),
                judgeResult.verdict() == Verdict.CE ? judgeResult.compileOutput() : null);
        try {
            return instantFeedbackProvider.evaluate(aiSubmission);
        } catch (InstantFeedbackFailedException e) {
            log.warn("AI 즉시 피드백 실패, 채점 결과만 저장: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 같은 사용자·문제·코드로 이전에 받은 AI 피드백(채점 결과가 같고 점수·이유가 모두 있는 것). 없으면 null.
     * DB의 '=' 비교는 대소문자를 구분하지 않으므로 코드 비교는 Java에서 한다(빈 줄·줄 끝 공백은 무시).
     */
    private ReusedFeedback findReusableFeedback(Long userId, SubmissionRequest request, JudgeResult judgeResult) {
        return submissionRepository
                .findTop20ByUserIdAndProblemIdAndFeedbackCommentIsNotNullOrderByIdDesc(userId, request.problemId())
                .stream()
                .filter(prev -> prev.getVerdict() == judgeResult.verdict()
                        && sameCode(request.code(), prev.getCode())
                        && prev.getTimeScore() != null && prev.getReadabilityScore() != null
                        && prev.getOriginalityScore() != null && !prev.getFeedbackComment().isBlank())
                .findFirst()
                .map(prev -> new ReusedFeedback(prev.getTimeScore(), prev.getReadabilityScore(),
                        prev.getOriginalityScore(), prev.getFeedbackComment()))
                .orElse(null);
    }

    /** 빈 줄과 줄 끝 공백은 무시하고 비교한다. 들여쓰기·대소문자 등 나머지는 그대로 비교한다. */
    private static boolean sameCode(String a, String b) {
        return a != null && b != null && normalizeForReuse(a).equals(normalizeForReuse(b));
    }

    private static String normalizeForReuse(String code) {
        return Arrays.stream(code.split("\\R"))
                .map(String::stripTrailing)
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining("\n"));
    }

    private record ReusedFeedback(BigDecimal timeScore, BigDecimal readabilityScore, BigDecimal originalityScore,
                                  String comment) {
    }

    /** AI에 넘기는 채점 결과 한 줄 요약. 예: "시간 초과 (5/8 통과)". */
    private static String judgeSummary(JudgeResult result) {
        String label = switch (result.verdict()) {
            case AC -> "정답";
            case WA -> "오답";
            case TLE -> "시간 초과";
            case RE -> "런타임 에러";
            case CE -> "컴파일 에러";
            case PENDING -> "채점 대기";
        };
        return "%s (%d/%d 통과)".formatted(label, result.passedCount(), result.totalCount());
    }

    /** 문제 조회·검증(404/400/403)과 테스트케이스 로딩까지만 담당 — 짧은 읽기 트랜잭션. */
    private Validated validate(SubmissionRequest request) {
        // 공개 전 회차 문제는 존재하지 않는 문제와 같은 404로 막는다(상세 조회와 동일 기준).
        Problem problem = problemRepository.findOpenById(request.problemId(), LocalDateTime.now(clock))
                .orElseThrow(() -> new ProblemNotFoundException(
                        "존재하지 않는 문제입니다. problemId=" + request.problemId()));

        if (request.language() != problem.getLanguage()) {
            throw new LanguageMismatchException(
                    "문제 언어(%s)와 제출 언어(%s)가 다릅니다.".formatted(problem.getLanguage(), request.language()));
        }

        Round round = problem.getRound();
        if (!round.isActive() || !LocalDateTime.now(clock).isBefore(round.getCloseAt().plusSeconds(1))) {
            throw new RoundClosedException("마감된 회차의 문제입니다. roundId=" + round.getId());
        }

        List<TestCaseIO> cases = testCaseRepository.findByProblemIdOrderByIdAsc(problem.getId()).stream()
                .map(this::toTestCaseIO)
                .toList();
        if (cases.isEmpty()) {
            throw new TestCaseNotConfiguredException("문제에 테스트케이스가 없습니다. problemId=" + problem.getId());
        }
        JudgeRequest judgeRequest = new JudgeRequest(request.language(), request.code(), cases);
        return new Validated(problem.getId(), problem.getDifficulty(), problem.getContent(), judgeRequest);
    }

    /** 채점 결과를 받은 뒤 점수 산정·is_latest 갱신·저장까지 — 짧은 쓰기 트랜잭션. */
    private SubmissionResponse persist(Long userId, SubmissionRequest request, Validated validated,
                                       JudgeResult judgeResult, InstantFeedback feedback, ReusedFeedback reused,
                                       LocalDateTime submittedAt) {
        BigDecimal baseScore = judgeResult.verdict() == Verdict.AC
                ? validated.difficulty().baseScore()
                : BigDecimal.ZERO.setScale(2);

        // 벌크 UPDATE라 영속성 컨텍스트를 거치지 않고 DB에 바로 반영된다. 이 트랜잭션
        // 안에서 기존 Submission을 다시 읽지 않고 새 엔티티만 insert하므로
        // clearAutomatically/flushAutomatically 없이도 순서가 어긋나지 않는다.
        submissionRepository.markPreviousNotLatest(userId, validated.problemId());

        User user = userRepository.getReferenceById(userId);
        Problem problem = problemRepository.getReferenceById(validated.problemId());
        // 요청에 isAnonymous가 없으면 제출 시점 사용자 기본값을 따르고, 있으면 그 값이 우선한다.
        boolean anonymous = request.isAnonymous() != null ? request.isAnonymous() : user.isAnonymousDefault();
        Submission submission = new Submission(user, problem, request.language(), request.code(), anonymous, submittedAt);

        // 엔티티는 "이 점수로 세팅해"라는 최종 지시만 받는다 — base/피드백 가산점의 합산은
        // 서비스 책임이고, 엔티티는 그 산출 과정을 몰라도 된다.
        BigDecimal finalScore;
        if (reused != null) {
            submission.applyFeedback(reused.timeScore(), reused.readabilityScore(), reused.originalityScore(),
                    reused.comment());
            finalScore = baseScore.add(reused.timeScore()).add(reused.readabilityScore())
                    .add(reused.originalityScore());
        } else if (feedback != null) {
            finalScore = baseScore.add(applyFeedback(submission, judgeResult.verdict(), feedback));
        } else {
            finalScore = baseScore;
        }
        submission.updateResult(judgeResult.verdict(), finalScore);
        submission.recordJudgeDetail(judgeResult.verdict() == Verdict.CE ? judgeResult.compileOutput() : null,
                judgeResult.passedCount(), judgeResult.totalCount());

        submissionRepository.save(submission);

        return SubmissionResponse.of(submission, judgeResult);
    }

    /**
     * WA일 땐 세 항목 모두 0점으로 가산점을 0에 묶어 두되, 코멘트는 그대로 노출한다.
     * AC일 땐 items를 category(enum)로 매칭해 순서에 의존하지 않고 세 점수를 뽑는다 —
     * evaluate()가 성공 리턴했는데도 셋 중 하나라도 빠졌다면 AI 모듈 계약 위반이므로
     * 조용히 넘기지 않고 즉시 실패시킨다.
     *
     * @return 세 항목 점수 합(피드백 가산점) — 최종 점수 계산에 쓰인다.
     */
    private BigDecimal applyFeedback(Submission submission, Verdict verdict, InstantFeedback feedback) {
        if (verdict != Verdict.AC) {
            BigDecimal zero = new BigDecimal("0.00");
            submission.applyFeedback(zero, zero, zero, feedback.toStoredComment());
            return zero;
        }

        BigDecimal timeScore = null;
        BigDecimal readabilityScore = null;
        BigDecimal originalityScore = null;
        for (FeedbackItem item : feedback.items()) {
            switch (item.category()) {
                case TIME -> timeScore = item.score();
                case READABILITY -> readabilityScore = item.score();
                case ORIGINALITY -> originalityScore = item.score();
            }
        }
        if (timeScore == null || readabilityScore == null || originalityScore == null) {
            throw new IllegalStateException(
                    "AI 피드백 항목이 3개(TIME/READABILITY/ORIGINALITY) 모두 있어야 합니다: " + feedback);
        }
        submission.applyFeedback(timeScore, readabilityScore, originalityScore, feedback.toStoredComment());
        return timeScore.add(readabilityScore).add(originalityScore);
    }

    /**
     * 정렬은 쿼리에 고정(submittedAt DESC, id DESC)돼 있어 클라이언트의 sort 파라미터는 버린다.
     * size는 {@link #MAX_HISTORY_PAGE_SIZE}로 제한. 필터는 전부 optional이고 기간은 [from, to) 반개구간.
     */
    public Page<SubmissionSummaryResponse> getMySubmissions(Long userId, OffsetDateTime from, OffsetDateTime to,
                                                            Long problemId, Pageable pageable,
                                                            ContentLang lang) {
        // OffsetDateTime 비교는 오프셋이 달라도 같은 순간(instant) 기준이다.
        if (from != null && to != null && !from.isBefore(to)) {
            throw new InvalidSubmissionPeriodException(
                    "조회 기간의 from은 to보다 앞서야 합니다. from=%s, to=%s".formatted(from, to));
        }
        return submissionRepository.findHistoryByUserId(userId, toServerTime(from), toServerTime(to), problemId,
                        toUnsortedCapped(pageable))
                .map(row -> SubmissionSummaryResponse.from(row, lang));
    }

    /** 집계 쿼리에 없는 난이도(채점 완료 제출 0건)는 null/0으로 채워 항상 EASY·NORMAL·HARD 순으로 내려준다. */
    public List<BestScoreResponse> getMyBestScores(Long userId) {
        Map<Difficulty, DifficultyBestScore> rows = submissionRepository.aggregateBestScoresByUserId(userId).stream()
                .collect(Collectors.toMap(DifficultyBestScore::getDifficulty, Function.identity()));
        return Arrays.stream(Difficulty.values())
                .map(difficulty -> {
                    DifficultyBestScore row = rows.get(difficulty);
                    return new BestScoreResponse(difficulty,
                            row == null ? null : row.getBestScore(),
                            difficulty.maxScore(),
                            row == null ? 0 : row.getSolvedCount());
                })
                .toList();
    }

    /** 정렬(최근 오답순)은 쿼리에 고정. solved가 null이면 전체를 내려준다. */
    public Page<WrongNoteResponse> getMyWrongNotes(Long userId, Boolean solved, Pageable pageable, ContentLang lang) {
        return submissionRepository.findWrongNotesByUserId(userId, solved, toUnsortedCapped(pageable))
                .map(row -> WrongNoteResponse.from(row, lang));
    }

    /** 클라이언트의 sort는 버리고 size를 {@link #MAX_HISTORY_PAGE_SIZE}로 제한한다. */
    private Pageable toUnsortedCapped(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_HISTORY_PAGE_SIZE));
    }

    /**
     * submitted_at은 오프셋 없는 KST 벽시계 시각(DATETIME)으로 저장되므로, 클라이언트가 어떤 오프셋으로
     * 보내든(Z, +09:00 등) 서버 시간대(clock — KST 고정)의 LocalDateTime으로 맞춘 뒤 비교한다.
     */
    private LocalDateTime toServerTime(OffsetDateTime time) {
        return time == null ? null : time.atZoneSameInstant(clock.getZone()).toLocalDateTime();
    }

    public SubmissionDetailResponse getSubmissionDetail(Long userId, Long submissionId, ContentLang lang) {
        Submission submission = submissionRepository.findDetailByIdAndUserId(submissionId, userId)
                .orElseThrow(() -> notFound(submissionId));
        return SubmissionDetailResponse.from(submission, lang);
    }

    /** 세 점수 컬럼이 하나라도 null이면 AI 피드백이 아직 준비되지 않은 것으로 보고 비운다 — 컨트롤러가 202로 처리. */
    public Optional<SubmissionFeedbackResponse> getFeedback(Long userId, Long submissionId, ContentLang lang) {
        Submission submission = submissionRepository.findByIdAndUserId(submissionId, userId)
                .orElseThrow(() -> notFound(submissionId));
        if (submission.aiScore() == null) {
            return Optional.empty();
        }
        return Optional.of(SubmissionFeedbackResponse.of(submission, feedbackComment(submission, lang)));
    }

    /**
     * 일본어로 처음 볼 때 번역해 저장하고, 다음부터는 저장한 번역을 쓴다. 점수는 다시 매기지 않는다.
     * 번역에 실패하면 한국어를 돌려주고 다음 조회 때 다시 시도한다.
     */
    private String feedbackComment(Submission submission, ContentLang lang) {
        String comment = submission.getFeedbackComment();
        if (lang != ContentLang.JA || submission.getFeedbackCommentJa() != null
                || comment == null || comment.isBlank()) {
            return lang.pick(comment, submission.getFeedbackCommentJa());
        }
        try {
            String translated = translator.translateFeedback(comment);
            writeTransaction.executeWithoutResult(
                    status -> submissionRepository.updateFeedbackCommentJa(submission.getId(), translated));
            return translated;
        } catch (TranslationFailedException e) {
            log.warn("피드백 번역 실패 — 한국어로 응답한다. submissionId={}: {}", submission.getId(), e.getMessage());
            return comment;
        }
    }

    /** 없는 제출과 남의 제출을 같은 404로 응답한다 — 제출 id의 존재 여부를 노출하지 않기 위해. */
    private SubmissionNotFoundException notFound(Long submissionId) {
        return new SubmissionNotFoundException("존재하지 않는 제출입니다. submissionId=" + submissionId);
    }

    private TestCaseIO toTestCaseIO(TestCase testCase) {
        return new TestCaseIO(testCase.getInput(), testCase.getExpectedOutput());
    }

    private record Validated(Long problemId, Difficulty difficulty, String problemStatement,
                             JudgeRequest judgeRequest) {
    }
}
