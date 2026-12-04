package com.cocky.cockyserver.domain.submission.judge;

/**
 * 채점 엔진이 적용하는 실행 제한. 엔진 설정 타입({@code infra.judge.JudgeProperties})을 도메인에 노출하지
 * 않으려고 {@link JudgeService} 포트가 이 레코드로 값만 넘긴다. 단위 변환(KB→MB 등)은 호출 측 책임.
 */
public record JudgeLimits(long timeLimitMs, int memoryLimitKb) {
}
