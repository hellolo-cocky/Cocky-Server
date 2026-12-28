package com.cocky.cockyserver.ai.dto;

/**
 * 일본어로 옮긴 문제.
 *
 * @param title     번역한 제목(200자 이하).
 * @param statement 번역한 지문. 섹션 제목(## 입력 등)과 예제는 원문 그대로다.
 */
public record TranslatedProblem(String title, String statement) {
}
