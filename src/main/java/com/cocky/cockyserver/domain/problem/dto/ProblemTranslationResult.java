package com.cocky.cockyserver.domain.problem.dto;

/** 일본어 번역 실행 결과. remaining은 실행 뒤에도 번역이 없는 문제 수다. */
public record ProblemTranslationResult(int translated, int failed, long remaining) {
}
