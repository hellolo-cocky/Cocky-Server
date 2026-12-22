package com.cocky.cockyserver.domain.problem.dto;

import java.util.Locale;

public enum ProblemSort {
    LATEST,
    POPULAR,
    DIFFICULTY,
    /** 정답률 오름차순. 제출 0건(정답률 null) 문제는 맨 뒤. */
    ACCURACY_ASC,
    /** 정답률 내림차순. 제출 0건(정답률 null) 문제는 맨 뒤. */
    ACCURACY_DESC;

    /**
     * 대소문자를 무시하고 enum 이름("accuracy_asc")과 Spring 정렬 표기("accuracy,asc")를 모두 받는다.
     * 프론트가 보내는 "createdAt,desc"(생성일 내림차순)는 LATEST로 받는다("createdAt,asc"는 지원하지 않는다).
     * 알 수 없는 값은 IllegalArgumentException(→ 400 INVALID_REQUEST).
     */
    public static ProblemSort parse(String value) {
        String normalized = value.strip().toUpperCase(Locale.ROOT).replaceAll("\\s*,\\s*", "_");
        if (normalized.equals("CREATEDAT_DESC")) {
            return LATEST;
        }
        return valueOf(normalized);
    }
}
