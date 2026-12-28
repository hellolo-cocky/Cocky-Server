package com.cocky.cockyserver.domain.admin.controller;

import com.cocky.cockyserver.domain.admin.dto.AdminGenerationLogsResponse;
import com.cocky.cockyserver.domain.admin.service.AdminService;
import com.cocky.cockyserver.domain.problem.dto.ProblemTranslationResult;
import com.cocky.cockyserver.domain.problem.service.ProblemTranslationService;
import com.cocky.cockyserver.domain.ranking.dto.RankingSnapshotResult;
import com.cocky.cockyserver.domain.ranking.service.RankingBatchService;
import com.cocky.cockyserver.domain.round.dto.RoundGenerationResult;
import com.cocky.cockyserver.domain.round.service.RoundSchedulerService;
import com.cocky.cockyserver.global.entity.PeriodType;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** ROLE_ADMIN 전용 — 접근 제어는 SecurityConfig의 "/api/v1/admin/**" 매처가 담당한다. */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final RoundSchedulerService roundSchedulerService;
    private final RankingBatchService rankingBatchService;
    private final AdminService adminService;
    private final ProblemTranslationService problemTranslationService;

    @PostMapping("/scheduler/round-generation")
    public ResponseEntity<RoundGenerationResult> triggerRoundGeneration(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        // date를 생략하면 내일(일요일이면 스킵). 직접 넘기면 일요일·오늘도 만들고, 이미 있으면 빠진 문제만 채운다.
        return ResponseEntity.ok(roundSchedulerService.triggerRoundGeneration(date));
    }

    /** 번역이 없는 문제를 최신순으로 일본어로 옮긴다. 매일 밤 자동으로 돌며, 바로 채우고 싶을 때 쓴다. */
    @PostMapping("/scheduler/problem-translation")
    public ResponseEntity<ProblemTranslationResult> triggerProblemTranslation(
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(problemTranslationService.translateMissing(Math.clamp(limit, 1, 50)));
    }

    @PostMapping("/scheduler/ranking-snapshot")
    public ResponseEntity<RankingSnapshotResult> triggerRankingSnapshot(
            @RequestParam(defaultValue = "TWO_DAY") PeriodType period) {
        RankingSnapshotResult result = switch (period) {
            case TWO_DAY -> rankingBatchService.generateTwoDaySnapshot();
            case WEEKLY -> rankingBatchService.generateWeeklySnapshot();
            case MONTHLY -> rankingBatchService.generateMonthlySnapshot();
        };
        return ResponseEntity.ok(result);
    }

    @GetMapping("/problem-generation-logs")
    public ResponseEntity<AdminGenerationLogsResponse> getFailedGenerationLogs() {
        return ResponseEntity.ok(adminService.getFailedGenerationLogs());
    }
}
