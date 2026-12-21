package com.cocky.cockyserver.domain.problem.entity;

import java.math.BigDecimal;

/** 문제 난이도와 전체 테스트케이스 AC 시 부여되는 base 점수(AI 피드백 30점은 별도 가산). */
public enum Difficulty {
    EASY(30),
    NORMAL(50),
    HARD(70);

    /** AI 즉시 피드백 가산점(time+readability+originality)의 최대 합. 난이도와 무관하게 공통이다. */
    private static final int MAX_AI_BONUS_SCORE = 30;

    private final int baseScore;

    Difficulty(int baseScore) {
        this.baseScore = baseScore;
    }

    public BigDecimal baseScore() {
        return BigDecimal.valueOf(baseScore).setScale(2);
    }

    /** 이 난이도 제출 하나가 받을 수 있는 최고 점수(base + AI 가산점 최대). */
    public BigDecimal maxScore() {
        return baseScore().add(BigDecimal.valueOf(MAX_AI_BONUS_SCORE));
    }
}
