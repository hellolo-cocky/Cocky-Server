package com.cocky.cockyserver.domain.submission.dto;

import com.cocky.cockyserver.domain.submission.entity.Submission;
import java.math.BigDecimal;

/**
 * status는 추가 필드다 — READY면 세 점수와 comment가 채워져 있고, FAILED면 AI 피드백이 만들어지지 않아(실패)
 * 점수가 모두 null이다. 이 경우에도 HTTP 200이며 다시 요청해도 피드백이 생기지 않는다.
 */
public record SubmissionFeedbackResponse(
        BigDecimal timeComplexityScore, BigDecimal readabilityScore, BigDecimal originalityScore, String comment,
        String status) {

    public static SubmissionFeedbackResponse from(Submission submission) {
        String status = submission.aiScore() == null ? "FAILED" : "READY";
        return new SubmissionFeedbackResponse(submission.getTimeScore(), submission.getReadabilityScore(),
                submission.getOriginalityScore(), submission.getFeedbackComment(), status);
    }
}
