package com.cocky.cockyserver.domain.feedback.controller;

import com.cocky.cockyserver.domain.feedback.FeedbackPeriod;
import com.cocky.cockyserver.domain.feedback.dto.PeriodFeedbackResponse;
import com.cocky.cockyserver.domain.feedback.service.FeedbackService;
import com.cocky.cockyserver.global.i18n.ContentLang;
import com.cocky.cockyserver.global.security.UserPrincipal;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/feedback")
@RequiredArgsConstructor
public class FeedbackController {

    private final FeedbackService feedbackService;

    @GetMapping("/periodic")
    public ResponseEntity<PeriodFeedbackResponse> getPeriodicFeedback(
            @AuthenticationPrincipal UserPrincipal principal, @RequestParam FeedbackPeriod period,
            @RequestParam(defaultValue = "true") boolean summary, Locale locale) {
        // summary=false면 AI 총평 없이 통계만 바로 돌려준다(aiSummary·studyRecommend는 null).
        return ResponseEntity.ok(PeriodFeedbackResponse.from(summary
                ? feedbackService.getPeriodicFeedbackWithStats(principal.userId(), period,
                        ContentLang.from(locale))
                : feedbackService.getPeriodicStatsOnly(principal.userId(), period)));
    }
}
