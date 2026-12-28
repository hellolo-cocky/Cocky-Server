package com.cocky.cockyserver.global.i18n;

import java.util.Locale;

/** 문제 본문·AI 피드백을 내려줄 언어. 요청의 Accept-Language 헤더로 정한다. */
public enum ContentLang {
    KO, JA;

    /** 일본어를 명시한 요청만 일본어로, 나머지는 전부 원문인 한국어로 응답한다. */
    public static ContentLang from(Locale locale) {
        return locale != null && Locale.JAPANESE.getLanguage().equals(locale.getLanguage()) ? JA : KO;
    }

    /** 일본어 요청이고 번역이 있을 때만 번역을, 아니면 한국어 원문을 고른다. */
    public String pick(String korean, String japanese) {
        return this == JA && japanese != null ? japanese : korean;
    }
}
