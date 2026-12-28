package com.cocky.cockyserver.ai.port;

/** 번역 실패. 호출부는 한국어 원문을 그대로 쓴다. */
public class TranslationFailedException extends RuntimeException {

    private final boolean retryable;

    public TranslationFailedException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
    }

    /** false면 키 오류·크레딧 소진이라 다른 문제를 번역해도 똑같이 실패한다. */
    public boolean isRetryable() {
        return retryable;
    }
}
