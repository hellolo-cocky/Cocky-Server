package com.cocky.cockyserver.domain.admin.dto;

import java.util.List;

/** logs는 기존 필드. page/size/totalElements/totalPages는 추가 필드(필터·페이지 조회용). */
public record AdminGenerationLogsResponse(
        List<AdminGenerationLogResponse> logs,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public AdminGenerationLogsResponse(List<AdminGenerationLogResponse> logs) {
        this(logs, 0, logs.size(), logs.size(), logs.isEmpty() ? 0 : 1);
    }
}
