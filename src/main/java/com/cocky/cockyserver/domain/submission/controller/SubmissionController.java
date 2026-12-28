package com.cocky.cockyserver.domain.submission.controller;

import com.cocky.cockyserver.domain.submission.dto.BestScoreResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionDetailResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionFeedbackResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionRequest;
import com.cocky.cockyserver.domain.submission.dto.SubmissionResponse;
import com.cocky.cockyserver.domain.submission.dto.SubmissionSummaryResponse;
import com.cocky.cockyserver.domain.submission.dto.WrongNoteResponse;
import com.cocky.cockyserver.domain.submission.service.SubmissionService;
import com.cocky.cockyserver.global.dto.PageResponse;
import com.cocky.cockyserver.global.i18n.ContentLang;
import com.cocky.cockyserver.global.security.UserPrincipal;
import jakarta.validation.Valid;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/submissions")
@RequiredArgsConstructor
public class SubmissionController {

    private final SubmissionService submissionService;

    @PostMapping
    public ResponseEntity<SubmissionResponse> submit(@AuthenticationPrincipal UserPrincipal principal,
                                                      @Valid @RequestBody SubmissionRequest request) {
        return ResponseEntity.ok(submissionService.submit(principal.userId(), request));
    }

    /**
     * 내 풀이 기록(최신순 고정 — 정렬은 서비스/쿼리가 정한다). from/to는 오프셋 포함 ISO-8601
     * (예: 2026-12-01T00:00:00+09:00), 기간은 [from, to) 반개구간. 쿼리스트링의 '+'는 %2B로 인코딩해야 한다.
     */
    @GetMapping("/me")
    public ResponseEntity<PageResponse<SubmissionSummaryResponse>> getMySubmissions(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) Long problemId,
            @PageableDefault(size = 20) Pageable pageable, Locale locale) {
        return ResponseEntity.ok(PageResponse.from(
                submissionService.getMySubmissions(principal.userId(), from, to, problemId, pageable,
                        ContentLang.from(locale))));
    }

    /** 난이도별 최고 점수. 항상 EASY·NORMAL·HARD 3건. */
    @GetMapping("/me/best-scores")
    public ResponseEntity<List<BestScoreResponse>> getMyBestScores(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(submissionService.getMyBestScores(principal.userId()));
    }

    /** 오답 노트(문제당 1건, 최근 오답순 고정). solved를 생략하면 전체. */
    @GetMapping("/me/wrong-notes")
    public ResponseEntity<PageResponse<WrongNoteResponse>> getMyWrongNotes(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) Boolean solved,
            @PageableDefault(size = 20) Pageable pageable, Locale locale) {
        return ResponseEntity.ok(PageResponse.from(
                submissionService.getMyWrongNotes(principal.userId(), solved, pageable, ContentLang.from(locale))));
    }

    @GetMapping("/me/{submissionId}")
    public ResponseEntity<SubmissionDetailResponse> getSubmission(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long submissionId,
            Locale locale) {
        return ResponseEntity.ok(submissionService.getSubmissionDetail(principal.userId(), submissionId,
                ContentLang.from(locale)));
    }

    @GetMapping("/{submissionId}/feedback")
    public ResponseEntity<SubmissionFeedbackResponse> getFeedback(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long submissionId,
            Locale locale) {
        return submissionService.getFeedback(principal.userId(), submissionId, ContentLang.from(locale))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.accepted().build());
    }
}
