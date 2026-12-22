package com.cocky.cockyserver.domain.user.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/**
 * GET /users/me/stats. 홈이 최근 제출 100건으로 직접 계산하던 값을 서버가 전체 제출로 계산한다.
 *
 * @param streakDays        연속으로 제출한 일수. 오늘 아직 제출 전이면 어제까지의 연속을 보여주고,
 *                          회차가 없는 일요일은 제출이 없어도 연속이 끊기지 않는다.
 * @param weeklySolvedCount 이번 주(월~일)에 정답(AC)을 받은 서로 다른 문제 수.
 * @param dailySubmissions  이번 주 월요일부터 일요일까지 요일별 제출 수(7개 고정).
 */
public record UserStatsResponse(int streakDays, int weeklySolvedCount, List<DailySubmission> dailySubmissions) {

    public record DailySubmission(LocalDate date, DayOfWeek dayOfWeek, long submissionCount) {
    }
}
