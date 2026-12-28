package com.cocky.cockyserver.ai.demo;

import com.cocky.cockyserver.ai.dto.TranslatedProblem;
import com.cocky.cockyserver.ai.port.Translator;

/** 데모 번역. 실제로 옮기지 않고 앞에 표시만 붙인다. */
public class DemoTranslator implements Translator {

    private static final String PREFIX = "(デモ) ";

    @Override
    public TranslatedProblem translateProblem(String title, String statement) {
        return new TranslatedProblem(PREFIX + title, PREFIX + statement);
    }

    @Override
    public String translateFeedback(String comment) {
        return PREFIX + comment;
    }
}
