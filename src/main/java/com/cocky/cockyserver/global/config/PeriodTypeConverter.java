package com.cocky.cockyserver.global.config;

import com.cocky.cockyserver.global.entity.PeriodType;
import java.util.Locale;
import org.springframework.core.convert.converter.Converter;

/**
 * {@code period} 요청 파라미터 변환. 이름이 TWO_DAY에서 ROUND로 바뀌었지만 프론트가 아직 {@code period=TWO_DAY}를
 * 보내므로 옛 이름도 ROUND로 받아 준다. 그 밖의 알 수 없는 값은 IllegalArgumentException(→ 400)이다.
 */
public class PeriodTypeConverter implements Converter<String, PeriodType> {

    private static final String LEGACY_ROUND = "TWO_DAY";

    @Override
    public PeriodType convert(String source) {
        String value = source.strip().toUpperCase(Locale.ROOT);
        if (LEGACY_ROUND.equals(value)) {
            return PeriodType.ROUND;
        }
        return PeriodType.valueOf(value);
    }
}
