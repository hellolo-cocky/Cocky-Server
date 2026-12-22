package com.cocky.cockyserver.domain.submission.entity;

public enum Verdict {
    AC,
    WA,
    TLE,
    RE,
    CE,
    PENDING,
    /** 메모리 초과. runner가 MLE를 알려줘도 {@code runner.report-mle=true}일 때만 저장한다(기본은 RE). */
    MLE
}
