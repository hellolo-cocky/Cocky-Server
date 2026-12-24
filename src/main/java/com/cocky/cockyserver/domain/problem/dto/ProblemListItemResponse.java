package com.cocky.cockyserver.domain.problem.dto;

import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.ProblemSubmissionStats;
import java.math.BigDecimal;
import java.util.List;

/** submissionCount/acceptanceRate는 {@link ProblemDetailResponse}와 같은 이름·계산이다(시도자 0명이면 acceptanceRate null). */
public record ProblemListItemResponse(
        Long problemId, String title, String language, String difficulty, List<String> tags,
        long submissionCount, BigDecimal acceptanceRate) {

    public static ProblemListItemResponse of(Problem problem, ProblemSubmissionStats stats) {
        return new ProblemListItemResponse(problem.getId(), problem.getTitle(),
                problem.getLanguage().name(), problem.getDifficulty().name(), List.of(),
                stats.getSubmissionCount(),
                ProblemDetailResponse.acceptanceRate(stats.getAcceptedUserCount(), stats.getAttemptedUserCount()));
    }
}
