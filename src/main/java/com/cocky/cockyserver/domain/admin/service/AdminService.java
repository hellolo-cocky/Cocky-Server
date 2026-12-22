package com.cocky.cockyserver.domain.admin.service;

import com.cocky.cockyserver.domain.admin.dto.AdminGenerationLogResponse;
import com.cocky.cockyserver.domain.admin.dto.AdminGenerationLogsResponse;
import com.cocky.cockyserver.domain.admin.entity.GenerationStatus;
import com.cocky.cockyserver.domain.admin.repository.AiGenerationLogRepository;
import com.cocky.cockyserver.domain.admin.entity.AiGenerationLog;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final AiGenerationLogRepository aiGenerationLogRepository;

    private static final int MAX_PAGE_SIZE = 100;

    /** roundId 또는 날짜로 거르고(둘 다 있으면 roundId 우선) 페이지로 본다. 최신순. */
    @Transactional(readOnly = true)
    public AdminGenerationLogsResponse getFailedGenerationLogs(Long roundId, LocalDate date, Integer page, Integer size) {
        int safePage = page == null ? 0 : Math.max(0, page);
        int safeSize = size == null || size < 1 ? 50 : Math.min(size, MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<AiGenerationLog> result;
        if (roundId != null) {
            result = aiGenerationLogRepository.findByStatusAndRoundId(GenerationStatus.FAILED, roundId, pageable);
        } else if (date != null) {
            result = aiGenerationLogRepository.findByStatusAndRoundRoundDate(GenerationStatus.FAILED, date, pageable);
        } else {
            result = aiGenerationLogRepository.findByStatus(GenerationStatus.FAILED, pageable);
        }
        return new AdminGenerationLogsResponse(
                result.getContent().stream().map(AdminGenerationLogResponse::from).toList(),
                safePage, safeSize, result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AdminGenerationLogsResponse getFailedGenerationLogs() {
        List<AdminGenerationLogResponse> logs = aiGenerationLogRepository
                .findTop50ByStatusOrderByCreatedAtDesc(GenerationStatus.FAILED).stream()
                .map(AdminGenerationLogResponse::from)
                .toList();
        return new AdminGenerationLogsResponse(logs);
    }
}
