package com.cocky.cockyserver.ai.exec;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LocalProcessExecutorEnvTest {

    @Test
    void 서버_설정_환경변수는_실행_프로세스에_넘기지_않는다() {
        ProcessBuilder pb = new ProcessBuilder("python3");
        pb.environment().put("DB_PASSWORD", "secret");
        pb.environment().put("OPENAI_API_KEY", "sk-secret");
        pb.environment().put("JWT_SECRET_KEY", "secret");
        pb.environment().put("PATH", "/usr/bin");
        pb.environment().put("LANG", "ko_KR.UTF-8");

        LocalProcessExecutor.restrictEnvironment(pb);

        assertThat(pb.environment()).doesNotContainKeys("DB_PASSWORD", "OPENAI_API_KEY", "JWT_SECRET_KEY");
        assertThat(pb.environment()).containsKeys("PATH", "LANG");
    }
}
