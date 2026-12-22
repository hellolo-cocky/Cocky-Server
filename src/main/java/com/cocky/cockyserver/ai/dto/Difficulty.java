package com.cocky.cockyserver.ai.dto;

/**
 * AI 모듈이 쓰는 난이도. 기본 점수는 백엔드의 {@code domain.problem.entity.Difficulty}가 계산한다.
 */
public enum Difficulty {
    EASY,
    NORMAL,
    HARD
}
