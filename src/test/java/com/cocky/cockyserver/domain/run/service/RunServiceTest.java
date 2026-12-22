package com.cocky.cockyserver.domain.run.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.run.config.RunProperties;
import com.cocky.cockyserver.domain.run.dto.CodeRunRequest;
import com.cocky.cockyserver.domain.run.exception.RunRateLimitExceededException;
import com.cocky.cockyserver.domain.submission.judge.JudgeBusyException;
import com.cocky.cockyserver.domain.submission.judge.JudgeExecutionException;
import com.cocky.cockyserver.domain.submission.judge.JudgeService;
import com.cocky.cockyserver.domain.submission.judge.RunRequest;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class RunServiceTest {

    private final JudgeService judge = mock(JudgeService.class);
    private final RunRateLimiter limiter = Mockito.spy(new RunRateLimiter(new RunProperties(2, 5), Clock.systemUTC()));
    private final RunService service = new RunService(judge, limiter);

    private CodeRunRequest request() {
        CodeRunRequest request = new CodeRunRequest(Language.PYTHON, "print(1)", "");
        return request;
    }

    @Test
    void 채점_서버_오류로_실패하면_호출_횟수를_되돌려_계속_실행할_수_있다() {
        when(judge.run(any(RunRequest.class))).thenThrow(new JudgeExecutionException("runner 오류", null));
        CodeRunRequest request = request();

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.run(1L, request)).isInstanceOf(JudgeExecutionException.class);
        }

        verify(limiter, Mockito.times(5)).refund(1L);
        // 한도(2)를 넘게 실패했는데도 한도 초과(429)가 아니라 계속 채점 서버 오류가 난다.
    }

    @Test
    void 채점_서버가_바쁜_경우도_되돌린다() {
        when(judge.run(any(RunRequest.class))).thenThrow(new JudgeBusyException("바쁨"));
        CodeRunRequest request = request();

        assertThatThrownBy(() -> service.run(1L, request)).isInstanceOf(JudgeBusyException.class);

        verify(limiter).refund(1L);
    }

    @Test
    void 정상_실행은_횟수를_되돌리지_않고_한도를_넘으면_거절한다() {
        CodeRunRequest request = request();

        assertThatCode(() -> service.run(1L, request)).doesNotThrowAnyException();
        assertThatCode(() -> service.run(1L, request)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.run(1L, request)).isInstanceOf(RunRateLimitExceededException.class);

        verify(limiter, Mockito.never()).refund(any());
    }
}
