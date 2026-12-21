package com.cocky.cockyserver.domain.problem.dto;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.ProblemSubmissionStats;
import java.math.BigDecimal;

/** submissionCount/acceptanceRate는 {@link ProblemDetailResponse}와 같은 이름·계산이다(시도자 0명이면 acceptanceRate null). */
public record ProblemSummaryResponse(Long problemId, String title, String language, Difficulty difficulty,
                                     long submissionCount, BigDecimal acceptanceRate) {

    public static ProblemSummaryResponse of(Problem problem, ProblemSubmissionStats stats) {
        return new ProblemSummaryResponse(
                problem.getId(), problem.getTitle(), problem.getLanguage().name(), problem.getDifficulty(),
                stats.getSubmissionCount(),
                ProblemDetailResponse.acceptanceRate(stats.getAcceptedUserCount(), stats.getAttemptedUserCount()));
    }
}
