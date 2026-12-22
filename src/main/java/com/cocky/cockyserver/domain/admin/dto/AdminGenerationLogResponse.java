package com.cocky.cockyserver.domain.admin.dto;

import com.cocky.cockyserver.domain.admin.entity.AiGenerationLog;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 실패한 문제 생성 시도 한 건. roundId/reason/failedAt은 기존 필드이고, 나머지(회차 날짜·순번·시도 횟수·
 * 언어·난이도)는 추가 필드다. language/difficulty는 V21 이전 기록에서는 null이다.
 */
public record AdminGenerationLogResponse(
        Long roundId,
        String reason,
        LocalDateTime failedAt,
        LocalDate roundDate,
        Integer sequenceNo,
        Integer retryCount,
        String language,
        String difficulty) {

    public static AdminGenerationLogResponse from(AiGenerationLog log) {
        return new AdminGenerationLogResponse(
                log.getRound().getId(), log.getErrorMessage(), log.getCreatedAt(),
                log.getRound().getRoundDate(), log.getSequenceNo(), log.getRetryCount(),
                log.getLanguage(), log.getDifficulty());
    }
}
