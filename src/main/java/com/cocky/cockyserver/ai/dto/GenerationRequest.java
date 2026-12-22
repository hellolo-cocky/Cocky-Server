package com.cocky.cockyserver.ai.dto;

import java.util.List;

/**
 * 백엔드 → AI 문제 생성 요청 (계약).
 *
 * @param languages       생성 대상 언어(보통 PYTHON/C/JAVA 전부).
 * @param difficulties    생성 대상 난이도(보통 EASY/NORMAL/HARD 전부).
 * @param weeklyTopic     이번 회차의 주제(예: "동적 프로그래밍"). 이름은 weekly지만 주제는 회차(매일)마다 바뀐다.
 * @param roundSubtype    회차 세부 유형(예: "메모이제이션").
 * @param pastTypes       지난 출제 유형 목록(프롬프트 중복 방지 힌트).
 * @param pastStatements  지난 문제 지문(중복 검사 대조용 — 백엔드가 넘겨줌).
 * @param existingTitles  같은 회차에 이미 있는 문제 제목(빠진 문제를 채울 때 제목 중복 방지용). 비어 있을 수 있다.
 */
public record GenerationRequest(
        List<Language> languages,
        List<Difficulty> difficulties,
        String weeklyTopic,
        String roundSubtype,
        List<String> pastTypes,
        List<String> pastStatements,
        List<String> existingTitles
) {
    public GenerationRequest(List<Language> languages, List<Difficulty> difficulties, String weeklyTopic,
                             String roundSubtype, List<String> pastTypes, List<String> pastStatements) {
        this(languages, difficulties, weeklyTopic, roundSubtype, pastTypes, pastStatements, List.of());
    }

    public GenerationRequest withExistingTitles(List<String> titles) {
        return new GenerationRequest(languages, difficulties, weeklyTopic, roundSubtype, pastTypes,
                pastStatements, titles == null ? List.of() : titles);
    }

    public static GenerationRequest fullRound(String weeklyTopic, String roundSubtype,
                                              List<String> pastTypes, List<String> pastStatements) {
        return new GenerationRequest(
                List.of(Language.values()),
                List.of(Difficulty.values()),
                weeklyTopic,
                roundSubtype,
                pastTypes == null ? List.of() : pastTypes,
                pastStatements == null ? List.of() : pastStatements
        );
    }
}
