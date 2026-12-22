package com.cocky.cockyserver.domain.submission.judge;

/**
 * 채점 포트. 백엔드(SubmissionService, RunService)는 이 인터페이스에만 의존한다.
 *
 * <p>엔진 구현체(cocky-runner, 스텁)는 {@code judge.engine} 설정으로 선택된다
 * ({@code infra.judge.JudgeConfig}) — 엔진 관련 타입/설정이 이 인터페이스 밖으로 새어나가면 안 된다.
 */
public interface JudgeService {

    JudgeResult judge(JudgeRequest request);

    /**
     * 채점 없이 코드를 한 번 실행한다(POST /api/v1/run). 이 기능을 지원하지 않는 엔진은
     * {@link UnsupportedOperationException}을 던진다.
     */
    RunResult run(RunRequest request);

    /**
     * 이 엔진이 채점·실행에 적용하는 기본 시간·메모리 제한. problem별 제한 컬럼이 없어 전 문제 공통값이다.
     * 문제 상세 응답처럼 제한값을 사용자에게 보여줄 때 쓴다.
     */
    JudgeLimits defaultLimits();

    /**
     * 언어별로 조정한 제한. 엔진이 언어별 제한을 두지 않으면 {@link #defaultLimits()}를 그대로 돌려준다.
     * 문제 상세처럼 사용자에게 보여주는 값이 실제 채점에 쓰이는 값과 같도록, 채점도 같은 값을 쓴다.
     */
    default JudgeLimits limitsFor(com.cocky.cockyserver.domain.problem.entity.Language language) {
        return defaultLimits();
    }
}
