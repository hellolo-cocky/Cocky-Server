package com.cocky.cockyserver.domain.submission.dto;

import com.cocky.cockyserver.domain.submission.entity.Submission;
import java.math.BigDecimal;

public record SubmissionFeedbackResponse(
        BigDecimal timeComplexityScore, BigDecimal readabilityScore, BigDecimal originalityScore, String comment) {

    public static SubmissionFeedbackResponse of(Submission submission, String comment) {
        return new SubmissionFeedbackResponse(submission.getTimeScore(), submission.getReadabilityScore(),
                submission.getOriginalityScore(), comment);
    }
}