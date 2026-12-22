package com.cocky.cockyserver.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UserStatsServiceTest {

    // 2026-07-08 수요일. 7/5 일요일, 7/6 월, 7/7 화.
    private static final LocalDate WED = LocalDate.of(2026, 7, 8);

    private Set<LocalDate> days(LocalDate... dates) {
        return new HashSet<>(Set.of(dates));
    }

    @Test
    void 제출이_100건을_넘어도_날짜_기준으로_연속을_센다() {
        // 하루 18건씩 10일 — 건수가 아니라 날짜 수가 연속 일수다.
        Set<LocalDate> tenDays = new HashSet<>();
        for (int i = 0; i < 10; i++) {
            tenDays.add(WED.minusDays(i));
        }
        // 일요일(7/5)은 위에서 이미 포함 — 6일 연속이 아니라 10일.
        assertThat(UserStatsService.computeStreak(tenDays, WED)).isEqualTo(10);
    }

    @Test
    void 오늘_아직_제출_전이면_어제까지의_연속을_보여준다() {
        assertThat(UserStatsService.computeStreak(days(WED.minusDays(1), WED.minusDays(2)), WED)).isEqualTo(2);
    }

    @Test
    void 하루_건너뛰면_연속이_끊긴다() {
        assertThat(UserStatsService.computeStreak(days(WED, WED.minusDays(2)), WED)).isEqualTo(1);
    }

    @Test
    void 일요일에_제출이_없어도_연속이_끊기지_않는다() {
        // 토(7/4) 제출 → 일(7/5) 없음 → 월(7/6) 제출 → 화(7/7) 제출 : 일요일을 건너뛰어 3일.
        Set<LocalDate> submitted = days(LocalDate.of(2026, 7, 4), LocalDate.of(2026, 7, 6), LocalDate.of(2026, 7, 7));
        assertThat(UserStatsService.computeStreak(submitted, LocalDate.of(2026, 7, 7))).isEqualTo(3);
    }

    @Test
    void 제출이_없으면_0이고_일요일만_건너뛰는_무한루프가_없다() {
        assertThat(UserStatsService.computeStreak(Set.of(), WED)).isZero();
    }

    @Test
    void 이번_주_시작은_월요일이고_일요일이면_방금_끝난_주의_월요일이다() {
        assertThat(UserStatsService.weekStart(WED)).isEqualTo(LocalDate.of(2026, 7, 6));
        assertThat(UserStatsService.weekStart(LocalDate.of(2026, 7, 12))).isEqualTo(LocalDate.of(2026, 7, 6));
    }
}
