package com.cocky.cockyserver.global.entity;

/**
 * feedback, ranking_snapshot이 공유하는 집계 주기. 배치 스케줄러가 두 테이블을 같은 주기로 함께 갱신하므로 공용으로 둔다.
 *
 * <p>ROUND는 예전 이름 TWO_DAY다(회차가 2일 주기에서 매일로 바뀌어 이름을 바꿨다). DB ENUM은 V26으로 바꿨고,
 * API 파라미터는 한동안 옛 이름 TWO_DAY도 ROUND로 받는다({@code PeriodTypeConverter}).
 */
public enum PeriodType {
    ROUND,
    WEEKLY,
    MONTHLY
}
