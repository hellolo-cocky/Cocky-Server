package com.cocky.cockyserver.global.security.jwt;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class JwtSecretGuardTest {

    private static final String STRONG = "a-very-strong-random-secret-key-0123456789abcdef";

    private static JwtProperties props(String secret) {
        return new JwtProperties(secret, 3_600_000L, 1_209_600_000L);
    }

    private static MockEnvironment prod() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        return env;
    }

    @Test
    void prod에서_기본_키면_기동_실패() {
        assertThatThrownBy(() -> new JwtSecretGuard(props(JwtSecretGuard.DEFAULT_SECRET), prod()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET_KEY");
    }

    @Test
    void prod에서_비어_있으면_기동_실패() {
        assertThatThrownBy(() -> new JwtSecretGuard(props(""), prod()))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtSecretGuard(props(null), prod()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prod에서_32바이트_미만이면_기동_실패() {
        assertThatThrownBy(() -> new JwtSecretGuard(props("short-secret-31-bytes-aaaaaaaaa"), prod()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32바이트");
    }

    @Test
    void prod에서_충분히_긴_키면_통과() {
        assertThatCode(() -> new JwtSecretGuard(props(STRONG), prod())).doesNotThrowAnyException();
    }

    @Test
    void prod가_아니면_기본_키여도_기동된다() {
        assertThatCode(() -> new JwtSecretGuard(props(JwtSecretGuard.DEFAULT_SECRET), new MockEnvironment()))
                .doesNotThrowAnyException();
    }
}
