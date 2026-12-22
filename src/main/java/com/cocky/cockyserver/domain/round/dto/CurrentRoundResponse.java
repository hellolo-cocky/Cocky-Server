package com.cocky.cockyserver.domain.round.dto;

import com.cocky.cockyserver.domain.round.entity.Round;
import java.time.DayOfWeek;
import java.time.LocalDateTime;

/**
 * isSunday는 회차 날짜가 일요일인지다. 스케줄러가 일요일 회차를 만들지 않아 지금은 항상 false다(일요일에는 열린 회차가
 * 없어 이 API가 404). 프론트가 쓰는 필드라 응답에서 지우지 않고 남겨 둔다 — 프론트가 쓰지 않는 것을 확인한 뒤 제거한다.
 */
public record CurrentRoundResponse(Long roundId, LocalDateTime openAt, LocalDateTime closeAt, boolean isSunday) {

    public static CurrentRoundResponse from(Round round) {
        boolean isSunday = round.getRoundDate().getDayOfWeek() == DayOfWeek.SUNDAY;
        return new CurrentRoundResponse(round.getId(), round.getOpenAt(), round.getCloseAt(), isSunday);
    }
}
