package com.cocky.cockyserver.domain.submission.dto;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** problem이 fetch join 되어 있어야 한다({@code SubmissionRepository.findDetailByIdAndUserId}). */
public record SubmissionDetailResponse(
        Long submissionId, Long problemId, String problemTitle, Difficulty difficulty, Language language,
        String code, Verdict verdict, BigDecimal score, BigDecimal aiScore,
        BigDecimal timeComplexityScore, BigDecimal readabilityScore, BigDecimal originalityScore, String comment,
        LocalDateTime submittedAt, String compileOutput, Integer passedCount, Integer totalCount) {

    public static SubmissionDetailResponse from(Submission submission, ContentLang lang) {
        return new SubmissionDetailResponse(submission.getId(), submission.getProblem().getId(),
                submission.getProblem().getTitle(lang), submission.getProblem().getDifficulty(),
                submission.getLanguage(), submission.getCode(), submission.getVerdict(), submission.getScore(),
                submission.aiScore(), submission.getTimeScore(), submission.getReadabilityScore(),
                submission.getOriginalityScore(),
                lang.pick(submission.getFeedbackComment(), submission.getFeedbackCommentJa()),
                submission.getSubmittedAt(),
                submission.getCompileOutput(), submission.getPassedCount(), submission.getTotalCount());
    }
}
