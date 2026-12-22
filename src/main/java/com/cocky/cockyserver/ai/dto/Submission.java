package com.cocky.cockyserver.ai.dto;

/**
 * 학생 제출 (즉시 피드백 입력).
 *
 * @param language   제출 언어.
 * @param difficulty 문제 난이도.
 * @param problemStatement 문제 지문(맥락).
 * @param code       제출 코드.
 * @param judgeSummary 채점 결과 요약(예: "시간 초과 (5/8 통과)"). null이면 채점 결과 없이 평가한다.
 * @param compileOutput 컴파일 에러 메시지(컴파일 에러일 때만, 없으면 null).
 */
public record Submission(
        Language language,
        Difficulty difficulty,
        String problemStatement,
        String code,
        String judgeSummary,
        String compileOutput
) {
    /** 채점 결과 없이 평가하는 호출(데모·테스트)용. */
    public Submission(Language language, Difficulty difficulty, String problemStatement, String code) {
        this(language, difficulty, problemStatement, code, null, null);
    }
}
