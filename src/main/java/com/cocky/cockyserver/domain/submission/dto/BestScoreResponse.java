package com.cocky.cockyserver.domain.submission.dto;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import java.math.BigDecimal;

/** 난이도별 내 최고 점수. bestScore는 채점 완료 제출이 하나도 없으면 null. */
public record BestScoreResponse(Difficulty difficulty, BigDecimal bestScore, BigDecimal maxScore, long solvedCount) {
}
