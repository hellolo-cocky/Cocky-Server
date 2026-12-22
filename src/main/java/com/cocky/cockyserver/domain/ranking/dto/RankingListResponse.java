package com.cocky.cockyserver.domain.ranking.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * rankings는 기존 필드. 나머지는 어느 기간의 랭킹인지 알려 주는 추가 필드다 — live(진행 중 실시간 집계 여부),
 * roundId/roundDate(TWO_DAY), periodStart/periodEnd(WEEKLY·MONTHLY), calculatedAt(스냅샷 생성 시각, 실시간이면 null).
 */
public record RankingListResponse(List<RankingEntryResponse> rankings, boolean live, Long roundId, LocalDate roundDate,
                                  LocalDate periodStart, LocalDate periodEnd, LocalDateTime calculatedAt) {

    /** 기간 정보 없이 목록만 있는 경우(기존 형태). */
    public RankingListResponse(List<RankingEntryResponse> rankings) {
        this(rankings, false, null, null, null, null, null);
    }

    public static RankingListResponse of(RankingView view, List<RankingEntryResponse> rankings) {
        return new RankingListResponse(rankings, view.live(), view.roundId(), view.roundDate(), view.periodStart(),
                view.periodEnd(), view.calculatedAt());
    }
}
