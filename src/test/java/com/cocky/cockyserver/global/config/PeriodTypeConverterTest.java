package com.cocky.cockyserver.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cocky.cockyserver.global.entity.PeriodType;
import org.junit.jupiter.api.Test;

class PeriodTypeConverterTest {

    private final PeriodTypeConverter converter = new PeriodTypeConverter();

    @Test
    void 옛_이름_TWO_DAY도_ROUND로_받는다() {
        assertThat(converter.convert("TWO_DAY")).isEqualTo(PeriodType.ROUND);
        assertThat(converter.convert("two_day")).isEqualTo(PeriodType.ROUND);
    }

    @Test
    void 새_이름은_그대로_받는다() {
        assertThat(converter.convert("ROUND")).isEqualTo(PeriodType.ROUND);
        assertThat(converter.convert("WEEKLY")).isEqualTo(PeriodType.WEEKLY);
        assertThat(converter.convert("MONTHLY")).isEqualTo(PeriodType.MONTHLY);
    }

    @Test
    void 알_수_없는_값은_거부한다() {
        assertThatThrownBy(() -> converter.convert("DAILY")).isInstanceOf(IllegalArgumentException.class);
    }
}
