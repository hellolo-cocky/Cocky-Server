package com.cocky.cockyserver.domain.submission.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cocky.cockyserver.ai.dto.FeedbackCategory;
import com.cocky.cockyserver.ai.dto.FeedbackItem;
import com.cocky.cockyserver.ai.dto.InstantFeedback;
import com.cocky.cockyserver.ai.port.InstantFeedbackProvider;
import com.cocky.cockyserver.ai.port.TranslationFailedException;
import com.cocky.cockyserver.ai.port.Translator;
import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.problem.entity.TestCase;
import com.cocky.cockyserver.domain.problem.exception.ProblemNotFoundException;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import com.cocky.cockyserver.domain.problem.repository.TestCaseRepository;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.submission.dto.SubmissionRequest;
import com.cocky.cockyserver.domain.submission.dto.SubmissionResponse;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.submission.exception.LanguageMismatchException;
import com.cocky.cockyserver.domain.submission.exception.RoundClosedException;
import com.cocky.cockyserver.domain.submission.exception.TestCaseNotConfiguredException;
import com.cocky.cockyserver.domain.submission.judge.JudgeResult;
import com.cocky.cockyserver.domain.submission.judge.JudgeService;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import com.cocky.cockyserver.global.exception.InputTooLargeException;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class SubmissionServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long PROBLEM_ID = 10L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 7, 8, 10, 0);

    @Mock
    private ProblemRepository problemRepository;

    @Mock
    private TestCaseRepository testCaseRepository;

    @Mock
    private SubmissionRepository submissionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private JudgeService judgeService;

    @Mock
    private InstantFeedbackProvider instantFeedbackProvider;

    @Mock
    private Translator translator;

    @Mock
    private PlatformTransactionManager transactionManager;

    private SubmissionService submissionService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        submissionService = new SubmissionService(problemRepository, testCaseRepository, submissionRepository,
                userRepository, judgeService, instantFeedbackProvider, translator, clock, transactionManager,
                mock(com.cocky.cockyserver.domain.run.service.RunRateLimiter.class));
    }

    private Round activeRound() {
        Round round = new Round(new Topic("배열", 1),
                LocalDate.of(2026, 7, 8), LocalDateTime.of(2026, 7, 8, 0, 0), LocalDateTime.of(2026, 7, 9, 0, 0));
        round.activate();
        return round;
    }

    private Problem problem(Round round, Language language, Difficulty difficulty) {
        return new Problem(round, "제목", "내용", language, difficulty, false);
    }

    private SubmissionRequest request(Language language) {
        return new SubmissionRequest(PROBLEM_ID, language, "print(1)", false);
    }

    private SubmissionRequest request(Language language, Boolean isAnonymous) {
        return new SubmissionRequest(PROBLEM_ID, language, "print(1)", isAnonymous);
    }

    @Test
    void problemNotFound_throws404() {
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.empty());

        assertThrows(ProblemNotFoundException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));
    }

    @Test
    void 공개_전_문제에_제출하면_404이고_채점하지_않는다() {
        // 공개 전 회차 문제는 findOpenById가 빈 결과를 돌려주므로 존재하지 않는 문제와 같은 경로로 막힌다.
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.empty());

        assertThrows(ProblemNotFoundException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));
        verify(judgeService, never()).judge(any());
    }

    @Test
    void languageMismatch_throws400() {
        Problem problem = problem(activeRound(), Language.JAVA, Difficulty.NORMAL);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));

        assertThrows(LanguageMismatchException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));
    }

    @Test
    void inactiveRound_throws403() {
        Round round = new Round(new Topic("배열", 1),
                LocalDate.of(2026, 7, 8), LocalDateTime.of(2026, 7, 8, 0, 0), LocalDateTime.of(2026, 7, 9, 0, 0));
        Problem problem = problem(round, Language.PYTHON, Difficulty.NORMAL);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));

        assertThrows(RoundClosedException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));
    }

    @Test
    void pastCloseAt_throws403() {
        Round round = new Round(new Topic("배열", 1),
                LocalDate.of(2026, 7, 6), LocalDateTime.of(2026, 7, 6, 0, 0), LocalDateTime.of(2026, 7, 7, 0, 0));
        round.activate();
        Problem problem = problem(round, Language.PYTHON, Difficulty.NORMAL);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));

        assertThrows(RoundClosedException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));
    }

    @Test
    void closeAt과_같은_초에는_아직_마감이_아니고_다음_초부터_마감이다() {
        // closeAt이 23:59:59 같은 "초" 단위 값이므로, 그 초가 끝나기 전(now == closeAt)에는 제출을 받는다.
        // 회차 검사를 통과했다면 다음 단계(테스트케이스 없음)에서 막힌다.
        Round open = new Round(new Topic("배열", 1), LocalDate.of(2026, 7, 8),
                LocalDateTime.of(2026, 7, 8, 0, 0), NOW);
        open.activate();
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem(open, Language.PYTHON, Difficulty.NORMAL)));
        assertThrows(com.cocky.cockyserver.domain.submission.exception.TestCaseNotConfiguredException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));

        Round closed = new Round(new Topic("배열", 1), LocalDate.of(2026, 7, 8),
                LocalDateTime.of(2026, 7, 8, 0, 0), NOW.minusSeconds(1));
        closed.activate();
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem(closed, Language.PYTHON, Difficulty.NORMAL)));
        assertThrows(RoundClosedException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));
    }

    @Test
    void acVerdictAwardsDifficultyBaseScoreAndRotatesLatest() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(problemRepository.getReferenceById(any())).thenReturn(problem);
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any()))
                .thenReturn(List.of(new TestCase(problem, "1", "1", true)));
        when(judgeService.judge(any())).thenReturn(new JudgeResult(Verdict.AC, 1, 1, 50, 1024));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        when(submissionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        SubmissionResponse response = submissionService.submit(USER_ID, request(Language.PYTHON));

        assertEquals(Verdict.AC, response.verdict());
        assertEquals(new BigDecimal("70.00"), response.score());
        assertEquals(1, response.passedCount());
        assertEquals(1, response.totalCount());
        verify(submissionRepository).markPreviousNotLatest(USER_ID, problem.getId());
    }

    private void stubAcSubmit(Problem problem, User user) {
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(problemRepository.getReferenceById(any())).thenReturn(problem);
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any()))
                .thenReturn(List.of(new TestCase(problem, "1", "1", true)));
        when(judgeService.judge(any())).thenReturn(new JudgeResult(Verdict.AC, 1, 1, 50, 1024));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        when(submissionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Submission previousWithFeedback(User user, Problem problem, String code) {
        Submission prev = new Submission(user, problem, Language.PYTHON, code, false);
        prev.updateResult(Verdict.AC, new BigDecimal("98.00"));
        prev.applyFeedback(new BigDecimal("9.00"), new BigDecimal("8.50"), new BigDecimal("7.00"), "이전 코멘트");
        return prev;
    }

    @Test
    void 같은_코드를_다시_제출하면_이전_AI_점수를_재사용하고_AI를_부르지_않는다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        stubAcSubmit(problem, user);
        when(submissionRepository.findTop20ByUserIdAndProblemIdAndFeedbackCommentIsNotNullOrderByIdDesc(
                USER_ID, PROBLEM_ID)).thenReturn(List.of(previousWithFeedback(user, problem, "print(1)")));

        SubmissionResponse response = submissionService.submit(USER_ID, request(Language.PYTHON));

        // HARD 기본 70 + 9 + 8.5 + 7
        assertEquals(new BigDecimal("94.50"), response.score());
        verifyNoInteractions(instantFeedbackProvider);
    }

    @Test
    void 대소문자만_다른_코드는_같은_코드로_보지_않고_AI를_새로_부른다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        stubAcSubmit(problem, user);
        when(submissionRepository.findTop20ByUserIdAndProblemIdAndFeedbackCommentIsNotNullOrderByIdDesc(
                USER_ID, PROBLEM_ID)).thenReturn(List.of(previousWithFeedback(user, problem, "PRINT(1)")));

        submissionService.submit(USER_ID, request(Language.PYTHON));

        verify(instantFeedbackProvider).evaluate(any());
    }

    @Test
    void 빈_줄과_줄_끝_공백만_다른_코드는_이전_AI_점수를_재사용한다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        stubAcSubmit(problem, user);
        when(submissionRepository.findTop20ByUserIdAndProblemIdAndFeedbackCommentIsNotNullOrderByIdDesc(
                USER_ID, PROBLEM_ID)).thenReturn(List.of(previousWithFeedback(user, problem,
                "import sys\n\ndef f():\n    return 1   \n\n\nprint(f())\n")));

        submissionService.submit(USER_ID, new SubmissionRequest(PROBLEM_ID, Language.PYTHON,
                "import sys\ndef f():\n    return 1\nprint(f())", false));

        verifyNoInteractions(instantFeedbackProvider);
    }

    @Test
    void 들여쓰기가_다른_코드는_재사용하지_않고_AI를_새로_부른다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        stubAcSubmit(problem, user);
        when(submissionRepository.findTop20ByUserIdAndProblemIdAndFeedbackCommentIsNotNullOrderByIdDesc(
                USER_ID, PROBLEM_ID)).thenReturn(List.of(previousWithFeedback(user, problem,
                "def f():\n    return 1\nprint(f())")));

        submissionService.submit(USER_ID, new SubmissionRequest(PROBLEM_ID, Language.PYTHON,
                "def f():\n  return 1\nprint(f())", false));

        verify(instantFeedbackProvider).evaluate(any());
    }

    @Test
    void 컴파일_에러면_에러_메시지와_통과_개수를_저장한다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        stubAcSubmit(problem, user);
        when(judgeService.judge(any()))
                .thenReturn(new JudgeResult(Verdict.CE, 0, 3, null, null, "Main.java:1: error: ';' expected"));
        ArgumentCaptor<Submission> captor = ArgumentCaptor.forClass(Submission.class);
        when(submissionRepository.save(captor.capture())).thenAnswer(invocation -> invocation.getArgument(0));

        submissionService.submit(USER_ID, request(Language.PYTHON));

        assertEquals("Main.java:1: error: ';' expected", captor.getValue().getCompileOutput());
        assertEquals(0, captor.getValue().getPassedCount());
        assertEquals(3, captor.getValue().getTotalCount());
    }

    @Test
    void nonAcVerdictScoresZero() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(problemRepository.getReferenceById(any())).thenReturn(problem);
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any()))
                .thenReturn(List.of(new TestCase(problem, "1", "1", true), new TestCase(problem, "2", "2", false)));
        when(judgeService.judge(any())).thenReturn(new JudgeResult(Verdict.WA, 1, 2, 50, 1024));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        when(submissionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        SubmissionResponse response = submissionService.submit(USER_ID, request(Language.PYTHON));

        assertEquals(Verdict.WA, response.verdict());
        assertEquals(new BigDecimal("0.00"), response.score());
        assertEquals(1, response.passedCount());
        assertEquals(2, response.totalCount());
    }

    private InstantFeedback feedbackWithReasons() {
        return new InstantFeedback(List.of(
                new FeedbackItem(FeedbackCategory.TIME, new BigDecimal("7.00"), "이중 반복문이 불필요"),
                new FeedbackItem(FeedbackCategory.READABILITY, new BigDecimal("10.00"), "이름이 명확"),
                new FeedbackItem(FeedbackCategory.ORIGINALITY, new BigDecimal("10.00"), "문제에 맞는 접근")),
                "꼼꼼한 분석가");
    }

    private Submission submitWith(Verdict verdict, InstantFeedback feedback) {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(problemRepository.getReferenceById(any())).thenReturn(problem);
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any()))
                .thenReturn(List.of(new TestCase(problem, "1", "1", true)));
        when(judgeService.judge(any())).thenReturn(new JudgeResult(verdict, 1, 1, 50, 1024));
        when(instantFeedbackProvider.evaluate(any())).thenReturn(feedback);
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        when(submissionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        submissionService.submit(USER_ID, request(Language.PYTHON));

        ArgumentCaptor<Submission> captor = ArgumentCaptor.forClass(Submission.class);
        verify(submissionRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void AC면_요약과_항목별_이유를_합쳐_feedbackComment에_저장한다() {
        Submission saved = submitWith(Verdict.AC, feedbackWithReasons());

        assertEquals("""
                꼼꼼한 분석가

                시간복잡도 효율: 이중 반복문이 불필요
                코드 가독성: 이름이 명확
                풀이 독창성: 문제에 맞는 접근""", saved.getFeedbackComment());
        assertEquals(new BigDecimal("7.00"), saved.getTimeScore());
    }

    @Test
    void 오답이어도_점수는_0이고_항목별_이유는_저장한다() {
        Submission saved = submitWith(Verdict.WA, feedbackWithReasons());

        assertEquals(new BigDecimal("0.00"), saved.getTimeScore());
        assertTrue(saved.getFeedbackComment().contains("시간복잡도 효율: 이중 반복문이 불필요"));
        assertTrue(saved.getFeedbackComment().startsWith("꼼꼼한 분석가\n\n"));
    }

    @Test
    void noTestCasesThrowsTestCaseNotConfigured() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any())).thenReturn(List.of());

        assertThrows(TestCaseNotConfiguredException.class,
                () -> submissionService.submit(USER_ID, request(Language.PYTHON)));
    }

    @Test
    void code가_60KB를_넘으면_InputTooLarge이고_DB와_엔진을_건드리지_않는다() {
        SubmissionRequest tooLarge = new SubmissionRequest(PROBLEM_ID, Language.PYTHON, "a".repeat(60 * 1024 + 1), false);

        assertThrows(InputTooLargeException.class, () -> submissionService.submit(USER_ID, tooLarge));

        verifyNoInteractions(problemRepository, testCaseRepository, judgeService, instantFeedbackProvider);
    }

    /** 한글은 문자당 3바이트 — 문자 수는 64K 미만이어도 바이트로 세면 초과다. */
    @Test
    void code_크기는_문자수가_아니라_UTF8_바이트로_센다() {
        SubmissionRequest multibyte = new SubmissionRequest(PROBLEM_ID, Language.PYTHON, "가".repeat(21_846), false);

        assertThrows(InputTooLargeException.class, () -> submissionService.submit(USER_ID, multibyte));
    }

    @Test
    void code가_정확히_60KB면_크기_검사를_통과한다() {
        // 크기 검사를 통과하면 다음 단계(문제 조회)로 넘어가므로 ProblemNotFound가 나야 한다.
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.empty());
        SubmissionRequest exact = new SubmissionRequest(PROBLEM_ID, Language.PYTHON, "a".repeat(60 * 1024), false);

        assertThrows(ProblemNotFoundException.class, () -> submissionService.submit(USER_ID, exact));
    }

    /** isAnonymous가 null이면 요청 시점 user.isAnonymousDefault() 값이 그대로 적용된다. */
    @Test
    void 요청의_isAnonymous가_null이면_사용자_기본값이_적용된다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        user.updateAnonymousDefault(true);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(problemRepository.getReferenceById(any())).thenReturn(problem);
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any()))
                .thenReturn(List.of(new TestCase(problem, "1", "1", true)));
        when(judgeService.judge(any())).thenReturn(new JudgeResult(Verdict.AC, 1, 1, 50, 1024));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        ArgumentCaptor<Submission> captor = ArgumentCaptor.forClass(Submission.class);
        when(submissionRepository.save(captor.capture())).thenAnswer(invocation -> invocation.getArgument(0));

        submissionService.submit(USER_ID, request(Language.PYTHON, null));

        assertTrue(captor.getValue().isAnonymous());
    }

    /** isAnonymous가 null이 아니면 요청 값이 사용자 기본값보다 우선한다. */
    @Test
    void 요청의_isAnonymous가_null이_아니면_요청_값이_우선한다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        // 사용자 기본값은 false지만 요청이 true를 명시 — 요청 값이 이겨야 한다.
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(problemRepository.getReferenceById(any())).thenReturn(problem);
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any()))
                .thenReturn(List.of(new TestCase(problem, "1", "1", true)));
        when(judgeService.judge(any())).thenReturn(new JudgeResult(Verdict.AC, 1, 1, 50, 1024));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        ArgumentCaptor<Submission> captor = ArgumentCaptor.forClass(Submission.class);
        when(submissionRepository.save(captor.capture())).thenAnswer(invocation -> invocation.getArgument(0));

        submissionService.submit(USER_ID, request(Language.PYTHON, true));

        assertTrue(captor.getValue().isAnonymous());
    }

    /** 사용자 기본값이 true여도 요청이 명시적으로 false면 실명(비익명)으로 저장된다. */
    @Test
    void 사용자_기본값이_true여도_요청이_false면_실명이다() {
        Problem problem = problem(activeRound(), Language.PYTHON, Difficulty.HARD);
        User user = new User(100L, "student@gsm.hs.kr", "홍길동", 2, 3, 15, "SW과", Role.STUDENT);
        user.updateAnonymousDefault(true);
        when(problemRepository.findOpenById(PROBLEM_ID, NOW)).thenReturn(Optional.of(problem));
        when(problemRepository.getReferenceById(any())).thenReturn(problem);
        when(testCaseRepository.findByProblemIdOrderByIdAsc(any()))
                .thenReturn(List.of(new TestCase(problem, "1", "1", true)));
        when(judgeService.judge(any())).thenReturn(new JudgeResult(Verdict.AC, 1, 1, 50, 1024));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        ArgumentCaptor<Submission> captor = ArgumentCaptor.forClass(Submission.class);
        when(submissionRepository.save(captor.capture())).thenAnswer(invocation -> invocation.getArgument(0));

        submissionService.submit(USER_ID, request(Language.PYTHON, false));

        assertFalse(captor.getValue().isAnonymous());
    }

    private Submission submissionWithFeedback() {
        Submission submission = new Submission(null, null, Language.PYTHON, "print(1)", false, NOW);
        submission.applyFeedback(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, "잘했어요");
        when(submissionRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(submission));
        return submission;
    }

    @Test
    void 한국어로_보면_피드백을_번역하지_않는다() {
        submissionWithFeedback();

        assertEquals("잘했어요", submissionService.getFeedback(USER_ID, 1L, ContentLang.KO).orElseThrow().comment());
        verifyNoInteractions(translator);
    }

    @Test
    void 피드백_번역에_실패하면_한국어를_돌려주고_저장하지_않는다() {
        submissionWithFeedback();
        when(translator.translateFeedback("잘했어요")).thenThrow(new TranslationFailedException("실패", null, true));

        assertEquals("잘했어요", submissionService.getFeedback(USER_ID, 1L, ContentLang.JA).orElseThrow().comment());
        verify(submissionRepository, never()).updateFeedbackCommentJa(any(), any());
    }
}
