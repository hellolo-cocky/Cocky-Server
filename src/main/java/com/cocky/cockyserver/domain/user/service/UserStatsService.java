package com.cocky.cockyserver.domain.user.service;

import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.DailyCount;
import com.cocky.cockyserver.domain.user.dto.UserStatsResponse;
import com.cocky.cockyserver.domain.user.dto.UserStatsResponse.DailySubmission;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 학습 통계(연속 풀이·이번 주 풀이 수·요일별 제출 수). 최근 N건이 아니라 전체 제출 기준이다. */
@Service
@RequiredArgsConstructor
public class UserStatsService {

    /** 연속 일수를 세는 최대 조회 범위. 이보다 긴 연속은 이 값에서 잘린다. */
    private static final int STREAK_LOOKBACK_DAYS = 400;

    private final SubmissionRepository submissionRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public UserStatsResponse getStats(Long userId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate weekStart = weekStart(today);
        LocalDate lookbackStart = today.minusDays(STREAK_LOOKBACK_DAYS);

        Map<LocalDate, Long> countsByDay = new HashMap<>();
        for (DailyCount row : submissionRepository.aggregateDailySubmissionCounts(
                userId, lookbackStart.atStartOfDay())) {
            countsByDay.put(row.getDay(), row.getCount());
        }

        List<DailySubmission> daily = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate date = weekStart.plusDays(i);
            daily.add(new DailySubmission(date, date.getDayOfWeek(), countsByDay.getOrDefault(date, 0L)));
        }

        int weeklySolved = Math.toIntExact(submissionRepository.countSolvedProblemsByUserAndPeriod(
                userId, weekStart.atStartOfDay(), weekStart.plusDays(7).atStartOfDay()));

        return new UserStatsResponse(computeStreak(countsByDay.keySet(), today), weeklySolved, daily);
    }

    /** 이번 주 월요일. 일요일이면 방금 끝난 주의 월요일(피드백 주간 기준과 같다). */
    static LocalDate weekStart(LocalDate today) {
        int daysSinceMonday = today.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue();
        return today.minusDays(daysSinceMonday);
    }

    /**
     * 제출이 있는 날을 오늘(없으면 어제)부터 거꾸로 센다. 일요일은 회차가 없으므로 제출이 없어도
     * 연속을 끊지 않고 건너뛴다(제출이 있으면 1일로 센다).
     */
    static int computeStreak(Set<LocalDate> submissionDays, LocalDate today) {
        LocalDate day = submissionDays.contains(today) ? today : today.minusDays(1);
        int streak = 0;
        for (int i = 0; i < STREAK_LOOKBACK_DAYS; i++) {
            if (submissionDays.contains(day)) {
                streak++;
            } else if (day.getDayOfWeek() != DayOfWeek.SUNDAY) {
                break;
            }
            day = day.minusDays(1);
        }
        return streak;
    }
}
