package com.cocky.cockyserver.global.security.jwt;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * prod 프로필에서 JWT 서명 키가 안전한지 기동 시점에 확인한다 (채점 엔진의 {@code JudgeConfig}와 같은 방식).
 *
 * <p>application.yml의 기본 키는 공개 레포에 올라가 있으므로 prod에서 그대로 쓰면 누구나 토큰을
 * 위조할 수 있다. prod가 아닐 때의 동작은 바꾸지 않고, 기본 키를 쓰면 WARN만 남긴다.
 * 키 값 자체는 로그에 싣지 않는다.
 */
@Component
public class JwtSecretGuard {

    /** application.yml의 로컬용 기본 키. 이 값이면 JWT_SECRET_KEY가 설정되지 않은 것이다. */
    static final String DEFAULT_SECRET =
            "local-dev-only-jwt-secret-key-please-change-in-production-0000000000";
    static final int MIN_SECRET_BYTES = 32;

    private static final Logger log = LoggerFactory.getLogger(JwtSecretGuard.class);

    public JwtSecretGuard(JwtProperties properties, Environment environment) {
        String secret = properties.secretKey();
        boolean prod = environment.acceptsProfiles(Profiles.of("prod"));
        boolean isDefault = DEFAULT_SECRET.equals(secret);

        if (prod) {
            if (secret == null || secret.isBlank()) {
                throw new IllegalStateException("prod 환경에서는 JWT_SECRET_KEY를 설정해야 합니다 (비어 있음).");
            }
            if (isDefault) {
                throw new IllegalStateException(
                        "prod 환경에서는 JWT_SECRET_KEY를 설정해야 합니다 (공개된 기본 키 사용 불가).");
            }
            if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
                throw new IllegalStateException(
                        "prod 환경에서 JWT_SECRET_KEY는 " + MIN_SECRET_BYTES + "바이트 이상이어야 합니다.");
            }
        } else if (isDefault) {
            log.warn("JWT_SECRET_KEY 미설정 — 공개된 로컬용 기본 키로 토큰을 서명합니다 (운영 사용 금지).");
        }
    }
}
