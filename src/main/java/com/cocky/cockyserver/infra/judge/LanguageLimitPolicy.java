package com.cocky.cockyserver.infra.judge;

import com.cocky.cockyserver.domain.problem.entity.Language;

/**
 * 언어별 시간 제한 배수. 같은 알고리즘이라도 Python은 C보다 훨씬 느리고 Java는 JVM 시작 시간이 있어,
 * 전 언어에 같은 제한을 쓰면 언어에 따라 유불리가 생긴다. 기본 제한({@code judge.default-time-limit-ms})을
 * 기준으로 C 1배, Java 2배 + 1초, Python 3배를 적용한다. 메모리 제한은 언어와 무관하게 그대로다.
 */
public final class LanguageLimitPolicy {

    private LanguageLimitPolicy() {
    }

    public static long timeLimitMs(Language language, long baseTimeLimitMs) {
        return switch (language) {
            case C -> baseTimeLimitMs;
            case JAVA -> baseTimeLimitMs * 2 + 1000;
            case PYTHON -> baseTimeLimitMs * 3;
        };
    }
}
