package com.cocky.cockyserver.domain.submission.judge;

/**
 * 채점 서버 자리가 없어 대기열에서 기다리다 제한 시간을 넘긴 경우(503, JUDGE_BUSY).
 * 채점 서버 고장(502)과 달리 잠시 뒤 다시 시도하면 되는 혼잡 상태다.
 */
public class JudgeBusyException extends JudgeExecutionException {

    public JudgeBusyException(String message) {
        super(message);
    }

    public JudgeBusyException(String message, Throwable cause) {
        super(message, cause);
    }
}
