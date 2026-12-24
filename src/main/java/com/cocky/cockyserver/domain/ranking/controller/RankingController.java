package com.cocky.cockyserver.domain.ranking.controller;

import com.cocky.cockyserver.domain.ranking.dto.RankingListResponse;
import com.cocky.cockyserver.domain.ranking.dto.RankingView;
import com.cocky.cockyserver.domain.ranking.entity.ScopeType;
import com.cocky.cockyserver.domain.ranking.service.RankingQueryService;
import com.cocky.cockyserver.global.entity.PeriodType;
import com.cocky.cockyserver.global.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rankings")
@RequiredArgsConstructor
public class RankingController {

    private final RankingQueryService rankingQueryService;

    @GetMapping
    public ResponseEntity<RankingListResponse> getRanking(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam PeriodType period, @RequestParam ScopeType scope) {
        Long viewerId = principal != null ? principal.userId() : null;
        RankingView view = rankingQueryService.getRankingView(period, scope);
        return ResponseEntity.ok(RankingListResponse.of(view, view.entries().stream()
                .map(entry -> entry.withIsMe(viewerId))
                .toList()));
    }
}
