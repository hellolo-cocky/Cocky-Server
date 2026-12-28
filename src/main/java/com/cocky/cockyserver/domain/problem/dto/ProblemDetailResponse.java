package com.cocky.cockyserver.domain.problem.dto;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.ProblemSubmissionStats;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 문제 상세 + 제출 통계 + 실행 제한.
 *
 * <p>acceptanceRate는 제출 수가 아니라 유저 기준(정답 유저 / 시도 유저, % 소수 1자리)이며 시도자가 0명이면 null.
 * timeLimitMs/memoryLimitMb는 problem별 컬럼이 없어 채점 엔진 공통 전역값(judge.*)을 그대로 내려준다.
 */
public record ProblemDetailResponse(
        Long problemId, String title, String content, String language, Difficulty difficulty,
        long submissionCount, long acceptedUserCount, long attemptedUserCount, BigDecimal acceptanceRate,
        long timeLimitMs, int memoryLimitMb) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public static ProblemDetailResponse of(Problem problem, ProblemSubmissionStats stats,
                                           long timeLimitMs, int memoryLimitMb, ContentLang lang) {
        long accepted = stats.getAcceptedUserCount();
        long attempted = stats.getAttemptedUserCount();
        return new ProblemDetailResponse(problem.getId(), problem.getTitle(lang), problem.getContent(lang),
                problem.getLanguage().name(), problem.getDifficulty(),
                stats.getSubmissionCount(), accepted, attempted, acceptanceRate(accepted, attempted),
                timeLimitMs, memoryLimitMb);
    }

    /** 상세·회차 문제·정답률 정렬이 같은 값을 쓰도록 공개한다. */
    public static BigDecimal acceptanceRate(long accepted, long attempted) {
        if (attempted == 0) {
            return null;
        }
        return BigDecimal.valueOf(accepted).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(attempted), 1, RoundingMode.HALF_UP);
    }
}
