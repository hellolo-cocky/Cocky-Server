package com.cocky.cockyserver.infra.judge;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.problem.entity.Language;
import org.junit.jupiter.api.Test;

class LanguageLimitPolicyTest {

    @Test
    void 기본_2000ms_기준으로_C는_1배_Java는_2배_더하기_1초_Python은_3배다() {
        assertThat(LanguageLimitPolicy.timeLimitMs(Language.C, 2000)).isEqualTo(2000);
        assertThat(LanguageLimitPolicy.timeLimitMs(Language.JAVA, 2000)).isEqualTo(5000);
        assertThat(LanguageLimitPolicy.timeLimitMs(Language.PYTHON, 2000)).isEqualTo(6000);
    }
}
