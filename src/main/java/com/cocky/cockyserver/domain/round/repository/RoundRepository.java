package com.cocky.cockyserver.domain.round.repository;

import com.cocky.cockyserver.domain.round.entity.Round;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * "마지막 회차" 류 조회는 전부 <b>문제가 1개 이상 있는 회차</b>만 대상으로 한다.
 * AI 생성이 전체 실패하면 문제 0개짜리 비활성 회차가 남는데(실패 로그 보관용),
 * 이를 마지막 회차로 치면 토픽 로테이션이 건너뛰어지고 랭킹/피드백이 빈 회차를 집계한다.
 * (is_active로 거르지 않는 이유: 플래그는 문제 생성 완료 여부이지 종료 여부가 아니다. Round.active 설명 참고.)
 */
public interface RoundRepository extends JpaRepository<Round, Long> {

    Optional<Round> findByActiveTrueAndOpenAtLessThanEqualAndCloseAtAfter(
            LocalDateTime openAtInclusive, LocalDateTime closeAtExclusive);

    /**
     * 지금 열려 있는 회차. 회차는 close_at(=23:59:59)이 지난 "그 1초가 끝날 때까지" 열려 있다고 본다 —
     * 즉 {@code open_at <= now < close_at + 1초}. 저장값(close_at)이나 API 응답은 바꾸지 않고 비교만
     * 끝을 포함하지 않는 구간으로 맞춰, 23:59:59.xxx 제출이 마감으로 거절되는 1초 공백을 없앤다.
     */
    default Optional<Round> findOpenRound(LocalDateTime now) {
        return findByActiveTrueAndOpenAtLessThanEqualAndCloseAtAfter(now, now.minusSeconds(1));
    }

    Optional<Round> findByRoundDate(LocalDate roundDate);

    String HAS_PROBLEMS = "exists (select 1 from Problem p where p.round = r)";

    @Query("select r from Round r left join fetch r.topic where " + HAS_PROBLEMS + " order by r.roundDate desc")
    List<Round> findRoundsWithProblemsOrderByRoundDateDesc(Pageable pageable);

    @Query("select r from Round r left join fetch r.topic where r.closeAt <= :now and " + HAS_PROBLEMS + " order by r.closeAt desc")
    List<Round> findClosedRoundsWithProblemsOrderByCloseAtDesc(@Param("now") LocalDateTime now, Pageable pageable);

    /** 토픽 로테이션 기준 "마지막 회차" — 문제가 있는 회차 중 가장 최근 날짜. */
    default Optional<Round> findTopRoundWithProblems() {
        return findRoundsWithProblemsOrderByRoundDateDesc(PageRequest.of(0, 1)).stream().findFirst();
    }

    @Query("select r from Round r left join fetch r.topic where r.roundDate < :date and " + HAS_PROBLEMS
            + " order by r.roundDate desc")
    List<Round> findRoundsWithProblemsBeforeOrderByRoundDateDesc(@Param("date") LocalDate date, Pageable pageable);

    /**
     * 대상 날짜보다 앞선 회차 중 가장 최근 것. 새 회차의 주제는 이 회차의 다음 순번이다 —
     * 회차를 미리 만들어 둔 경우에도 그 뒤 날짜가 기준이 되어 같은 주제가 반복되지 않는다.
     */
    default Optional<Round> findTopRoundWithProblemsBefore(LocalDate date) {
        return findRoundsWithProblemsBeforeOrderByRoundDateDesc(date, PageRequest.of(0, 1)).stream().findFirst();
    }

    /** 랭킹 배치·기간 피드백이 대상으로 삼을 "가장 최근에 마감된" 회차(문제 있는 회차만). */
    default Optional<Round> findTopClosedRoundWithProblems(LocalDateTime now) {
        // 마감 판정도 열림 판정과 같은 기준(close_at + 1초 이후)으로 맞춘다.
        return findClosedRoundsWithProblemsOrderByCloseAtDesc(now.minusSeconds(1), PageRequest.of(0, 1)).stream().findFirst();
    }
}
