package com.cocky.cockyserver.ai.port;

import com.cocky.cockyserver.ai.dto.TranslatedProblem;

/** 한국어 → 일본어 번역 포트. 실패하면 {@link TranslationFailedException}만 나간다. */
public interface Translator {

    /** 프로그램이 출력할 한국어 문구("없음" 등)는 번역하지 않고 남긴다. 번역하면 지문대로 풀어도 오답이 된다. */
    TranslatedProblem translateProblem(String title, String statement);

    /** 제출 피드백 코멘트. 프론트가 파싱하는 "항목명: " 표시는 한국어 그대로 둔다. */
    String translateFeedback(String comment);
}
