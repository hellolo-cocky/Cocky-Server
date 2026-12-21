package com.cocky.cockyserver.ai.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * AI → 백엔드 생성 문제 (계약). 저장·정답검증 재사용은 백엔드 몫.
 *
 * @param language   대상 언어.
 * @param difficulty 난이도.
 * @param title      문제 제목.
 * @param statement  문제 지문.
 * @param examples   예제 입출력(output은 실행으로 확정됨). 지문에는 첫 번째 예제만 공개된다.
 * @param hiddenTests 숨김 테스트(input은 AI, output은 검증된 answerCode 실행 결과). 지문·API에 노출 금지, 채점 전용.
 * @param answerCode 정답 코드(검증 통과 확인됨).
 * @param subtype    회차 세부 유형.
 */
public record GeneratedProblem(
        Language language,
        Difficulty difficulty,
        String title,
        String statement,
        List<ExampleIo> examples,
        List<ExampleIo> hiddenTests,
        String answerCode,
        String subtype
) {

    /** 문제당 테스트케이스 상한(예제 + 숨김). */
    public static final int MAX_TEST_CASES = 8;

    /** 숨김 테스트가 없는 문제(데모·구버전 호출부). */
    public GeneratedProblem(Language language, Difficulty difficulty, String title, String statement,
                            List<ExampleIo> examples, String answerCode, String subtype) {
        this(language, difficulty, title, statement, examples, List.of(), answerCode, subtype);
    }

    /**
     * DB에 저장할 전체 테스트케이스(예제 → 숨김 순, 최대 {@link #MAX_TEST_CASES}개).
     * 첫 번째(지문에 공개되는 예제 1번)만 is_sample=true로 저장한다.
     */
    public List<ExampleIo> allTestCases() {
        List<ExampleIo> all = new ArrayList<>(examples);
        all.addAll(hiddenTests);
        return all.size() <= MAX_TEST_CASES ? all : new ArrayList<>(all.subList(0, MAX_TEST_CASES));
    }
}
