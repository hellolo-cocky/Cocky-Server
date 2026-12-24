package com.cocky.cockyserver.domain.round.dto;

import com.cocky.cockyserver.domain.round.entity.Round;
import java.time.LocalDateTime;

public record CurrentRoundResponse(Long roundId, LocalDateTime openAt, LocalDateTime closeAt) {

    public static CurrentRoundResponse from(Round round) {
        return new CurrentRoundResponse(round.getId(), round.getOpenAt(), round.getCloseAt());
    }
}
