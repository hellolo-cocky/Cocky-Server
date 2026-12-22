package com.cocky.cockyserver.global.exception;

import com.cocky.cockyserver.ai.port.NicknameGenerationFailedException;
import com.cocky.cockyserver.ai.port.PeriodFeedbackFailedException;
import com.cocky.cockyserver.domain.auth.exception.OAuthCodeInvalidException;
import com.cocky.cockyserver.domain.auth.exception.OAuthServerException;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenExpiredException;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenInvalidException;
import com.cocky.cockyserver.domain.auth.exception.SignupNotAllowedException;
import com.cocky.cockyserver.domain.post.exception.PostForbiddenException;
import com.cocky.cockyserver.domain.post.exception.PostNotFoundException;
import com.cocky.cockyserver.domain.problem.exception.ProblemNotFoundException;
import com.cocky.cockyserver.domain.ranking.exception.UnsupportedRankingCombinationException;
import com.cocky.cockyserver.domain.round.exception.RoundNotFoundException;
import com.cocky.cockyserver.domain.run.exception.RunRateLimitExceededException;
import com.cocky.cockyserver.domain.submission.exception.InvalidSubmissionPeriodException;
import com.cocky.cockyserver.domain.submission.exception.LanguageMismatchException;
import com.cocky.cockyserver.domain.submission.exception.RoundClosedException;
import com.cocky.cockyserver.domain.submission.exception.SubmissionNotFoundException;
import com.cocky.cockyserver.domain.submission.exception.TestCaseNotConfiguredException;
import com.cocky.cockyserver.domain.submission.judge.JudgeBusyException;
import com.cocky.cockyserver.domain.submission.judge.JudgeExecutionException;
import com.cocky.cockyserver.domain.topic.exception.TopicNotFoundException;
import com.cocky.cockyserver.domain.user.exception.UserNotFoundException;
import com.cocky.cockyserver.global.security.AuthErrorCode;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** JwtAuthenticationEntryPoint의 401 응답과 동일한 {code, message} 형태로 에러를 내려준다. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequest(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse("요청 값이 올바르지 않습니다.");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_REQUEST", message));
    }

    @ExceptionHandler(OAuthCodeInvalidException.class)
    public ResponseEntity<ErrorResponse> handleOAuthCodeInvalid(OAuthCodeInvalidException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse("OAUTH_CODE_INVALID", e.getMessage()));
    }

    @ExceptionHandler(SignupNotAllowedException.class)
    public ResponseEntity<ErrorResponse> handleSignupNotAllowed(SignupNotAllowedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse("SIGNUP_NOT_ALLOWED", e.getMessage()));
    }

    @ExceptionHandler(OAuthServerException.class)
    public ResponseEntity<ErrorResponse> handleOAuthServerError(OAuthServerException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ErrorResponse("OAUTH_SERVER_ERROR", e.getMessage()));
    }

    @ExceptionHandler(RefreshTokenExpiredException.class)
    public ResponseEntity<ErrorResponse> handleRefreshTokenExpired(RefreshTokenExpiredException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse(AuthErrorCode.TOKEN_EXPIRED.name(), AuthErrorCode.TOKEN_EXPIRED.message()));
    }

    @ExceptionHandler(RefreshTokenInvalidException.class)
    public ResponseEntity<ErrorResponse> handleRefreshTokenInvalid(RefreshTokenInvalidException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse(AuthErrorCode.TOKEN_INVALID.name(), AuthErrorCode.TOKEN_INVALID.message()));
    }

    @ExceptionHandler(RoundNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleRoundNotFound(RoundNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("ROUND_NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(ProblemNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleProblemNotFound(ProblemNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("PROBLEM_NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(LanguageMismatchException.class)
    public ResponseEntity<ErrorResponse> handleLanguageMismatch(LanguageMismatchException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("LANGUAGE_MISMATCH", e.getMessage()));
    }

    @ExceptionHandler(RoundClosedException.class)
    public ResponseEntity<ErrorResponse> handleRoundClosed(RoundClosedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse("ROUND_CLOSED", e.getMessage()));
    }

    /** 채점 대기열 대기 초과/runner 혼잡(429) — 502보다 구체적인 핸들러가 우선한다. */
    @ExceptionHandler(JudgeBusyException.class)
    public ResponseEntity<ErrorResponse> handleJudgeBusy(JudgeBusyException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "5")
                .body(new ErrorResponse("JUDGE_BUSY", e.getMessage()));
    }

    @ExceptionHandler(JudgeExecutionException.class)
    public ResponseEntity<ErrorResponse> handleJudgeExecutionFailed(JudgeExecutionException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ErrorResponse("JUDGE_EXECUTION_FAILED", e.getMessage()));
    }

    @ExceptionHandler(InputTooLargeException.class)
    public ResponseEntity<ErrorResponse> handleInputTooLarge(InputTooLargeException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_REQUEST", e.getMessage()));
    }

    @ExceptionHandler(RunRateLimitExceededException.class)
    public ResponseEntity<ErrorResponse> handleRunRateLimitExceeded(RunRateLimitExceededException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()))
                .body(new ErrorResponse("RATE_LIMIT_EXCEEDED", e.getMessage()));
    }

    /** ai.port.PeriodFeedbackProvider#summarize 실패(OpenAI 호출/파싱/빈 응답) — 단계 2. */
    @ExceptionHandler(PeriodFeedbackFailedException.class)
    public ResponseEntity<ErrorResponse> handlePeriodFeedbackFailed(PeriodFeedbackFailedException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponse("PERIOD_FEEDBACK_FAILED", e.getMessage()));
    }

    /** ai.port.NicknameGenerator#generate 실패(AI 호출/중복 5회 소진 통일) — 단계 3. */
    @ExceptionHandler(NicknameGenerationFailedException.class)
    public ResponseEntity<ErrorResponse> handleNicknameGenerationFailed(NicknameGenerationFailedException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponse("NICKNAME_GENERATION_FAILED", e.getMessage()));
    }

    @ExceptionHandler(TestCaseNotConfiguredException.class)
    public ResponseEntity<ErrorResponse> handleTestCaseNotConfigured(TestCaseNotConfiguredException e) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("TEST_CASE_NOT_CONFIGURED", e.getMessage()));
    }

    @ExceptionHandler(UnsupportedRankingCombinationException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedRankingCombination(
            UnsupportedRankingCombinationException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("UNSUPPORTED_RANKING_COMBINATION", e.getMessage()));
    }

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("USER_NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(InvalidSubmissionPeriodException.class)
    public ResponseEntity<ErrorResponse> handleInvalidSubmissionPeriod(InvalidSubmissionPeriodException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_PERIOD", e.getMessage()));
    }

    @ExceptionHandler(SubmissionNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleSubmissionNotFound(SubmissionNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("SUBMISSION_NOT_FOUND", e.getMessage()));
    }

    /** language/difficulty/sort 등 @RequestParam enum 값이 유효하지 않을 때(400). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        String message = "요청 값이 올바르지 않습니다: %s=%s".formatted(e.getName(), e.getValue());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_REQUEST", message));
    }

    /** 필수 @RequestParam 누락(예: /rankings의 period/scope) — Spring 기본 400 대신 {code, message}로 통일. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_REQUEST", "필수 파라미터 '%s'가 없습니다.".formatted(e.getParameterName())));
    }

    /** JSON 문법 오류·enum 값 오류·본문 누락 등 요청 본문을 읽지 못한 경우(400) — Spring 기본 응답 대신 {code, message}로 통일. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_REQUEST", "요청 본문 형식이 올바르지 않습니다."));
    }

    @ExceptionHandler(TopicNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleTopicNotFound(TopicNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("TOPIC_NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(PostNotFoundException.class)
    public ResponseEntity<ErrorResponse> handlePostNotFound(PostNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("POST_NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(PostForbiddenException.class)
    public ResponseEntity<ErrorResponse> handlePostForbidden(PostForbiddenException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse("POST_FORBIDDEN", e.getMessage()));
    }

    /** 권한 부족(컨트롤러 안에서 던져진 경우). 필터 단계의 403은 JwtAccessDeniedHandler가 처리한다. */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse("FORBIDDEN", "접근 권한이 없습니다."));
    }

    /**
     * 위에서 개별로 다루지 않은 나머지 예외. 404(없는 경로)·405·415처럼 Spring이 상태 코드를 알고 있는
     * 예외({@link org.springframework.web.ErrorResponse})는 그 상태 그대로 {code, message}로 내리고,
     * 그 외는 500 INTERNAL_ERROR로 내리되 내부 메시지는 노출하지 않는다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse springError) {
            HttpStatus status = HttpStatus.resolve(springError.getStatusCode().value());
            String code = status != null ? status.name() : "ERROR";
            return ResponseEntity.status(springError.getStatusCode())
                    .body(new ErrorResponse(code, status != null ? status.getReasonPhrase() : "요청을 처리할 수 없습니다."));
        }
        log.error("처리하지 않은 예외", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("INTERNAL_ERROR", "서버 오류가 발생했습니다."));
    }
}
