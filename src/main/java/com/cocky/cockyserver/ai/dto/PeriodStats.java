package com.cocky.cockyserver.ai.dto;

import java.util.Map;

/**
 * 기간 통계 (백엔드가 집계해 넘김 → AI는 총평만 생성).
 *
 * @param languageCounts   언어별 "푼 문제 수" — AC를 받은 서로 다른 문제 수(중복 없음).
 * @param difficultyCounts 난이도별 "푼 문제 수" — AC를 받은 서로 다른 문제 수(중복 없음).
 * @param wrongTypeCounts  틀린 유형별 빈도(제출 기준).
 * @param submissionCount  제출 수 — 정답·오답 모두 센 횟수(PENDING 제외). 푼 문제 수와 다르다.
 * @param solvedCount      푼 문제 수 — AC를 받은 서로 다른 문제 수.
 * @param nextTopic        다음 기간 대주제(주간/월간 예습 추천용, null 가능).
 */
public record PeriodStats(
        Map<Language, Integer> languageCounts,
        Map<Difficulty, Integer> difficultyCounts,
        Map<String, Integer> wrongTypeCounts,
        int submissionCount,
        int solvedCount,
        String nextTopic
) {
}
