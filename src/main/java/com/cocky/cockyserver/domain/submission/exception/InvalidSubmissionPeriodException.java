package com.cocky.cockyserver.domain.submission.exception;

/** 풀이 기록 조회 기간 필터에서 from >= to 인 경우(400)를 나타낸다 — 기간은 [from, to) 반개구간이라 빈 구간도 막는다. */
public class InvalidSubmissionPeriodException extends RuntimeException {

    public InvalidSubmissionPeriodException(String message) {
        super(message);
    }
}
