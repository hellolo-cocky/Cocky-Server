package com.cocky.cockyserver.infra.judge0;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.submission.judge.JudgeLimits;
import com.cocky.cockyserver.infra.judge.JudgeProperties;
import org.junit.jupiter.api.Test;

/** Judge0AdapterIT는 실제 Judge0가 필요해 기본 빌드에서 제외되므로, Judge0 호출이 없는 defaultLimits만 따로 검증한다. */
class Judge0AdapterLimitsTest {

    @Test
    void 기본_제한은_judge_설정값을_그대로_돌려준다() {
        Judge0Adapter adapter = new Judge0Adapter(null, new LanguageMapper(),
                new JudgeProperties("judge0", 1500, 65536));

        assertThat(adapter.defaultLimits()).isEqualTo(new JudgeLimits(1500, 65536));
    }
}
