package com.cocky.cockyserver.domain.problem.controller;

import com.cocky.cockyserver.domain.problem.dto.ProblemSort;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** sort 쿼리 파라미터를 {@link ProblemSort#parse}로 변환한다(Boot가 MVC 변환 서비스에 자동 등록). */
@Component
public class ProblemSortConverter implements Converter<String, ProblemSort> {

    @Override
    public ProblemSort convert(String source) {
        return ProblemSort.parse(source);
    }
}
