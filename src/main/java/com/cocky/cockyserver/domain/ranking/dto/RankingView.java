package com.cocky.cockyserver.domain.ranking.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 랭킹 목록과 "어느 기간의 랭킹인지" 정보. live=true면 진행 중인 기간을 요청 시점에 집계한 값이고,
 * false면 마감된 기간의 스냅샷이다. TWO_DAY는 roundId/roundDate, WEEKLY·MONTHLY는 periodStart/periodEnd를 채운다.
 * calculatedAt은 스냅샷을 만든 시각이며 실시간 랭킹이나 빈 결과에서는 null이다.
 */
public record RankingView(List<RankingEntryResponse> entries, boolean live, Long roundId, LocalDate roundDate,
                          LocalDate periodStart, LocalDate periodEnd, LocalDateTime calculatedAt) {

    public static RankingView empty() {
        return new RankingView(List.of(), false, null, null, null, null, null);
    }
}
