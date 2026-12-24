package com.cocky.cockyserver.domain.ranking.repository;

import com.cocky.cockyserver.domain.ranking.entity.RankingSnapshot;
import com.cocky.cockyserver.domain.ranking.entity.ScopeType;
import com.cocky.cockyserver.global.entity.PeriodType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RankingSnapshotRepository extends JpaRepository<RankingSnapshot, Long> {

    /** 스냅샷이 있는 회차 중 <b>회차 날짜가 가장 늦은</b> 회차의 id(id 순서가 아니라 날짜 순서). */
    @Query("select max(r.round.id) from RankingSnapshot r "
            + "where r.periodType = :periodType and r.scopeType = :scopeType and r.round is not null "
            + "and r.round.roundDate = (select max(x.round.roundDate) from RankingSnapshot x "
            + "where x.periodType = :periodType and x.scopeType = :scopeType and x.round is not null)")
    Optional<Long> findLatestRoundId(@Param("periodType") PeriodType periodType,
                                      @Param("scopeType") ScopeType scopeType);

    @Query("select r from RankingSnapshot r join fetch r.user join fetch r.round "
            + "where r.periodType = :periodType and r.scopeType = :scopeType and r.round.id = :roundId "
            + "order by r.rank asc")
    List<RankingSnapshot> findAllByPeriodTypeAndScopeTypeAndRoundIdOrderByRankAsc(
            @Param("periodType") PeriodType periodType, @Param("scopeType") ScopeType scopeType,
            @Param("roundId") Long roundId);

    boolean existsByPeriodTypeAndScopeTypeAndRoundId(PeriodType periodType, ScopeType scopeType, Long roundId);

    boolean existsByPeriodTypeAndScopeTypeAndPeriodKey(
            PeriodType periodType, ScopeType scopeType, String periodKey);

    /**
     * WEEKLY/MONTHLY 조회 전용. period_key는 문자열 MAX라 TWO_DAY(round_id 문자열, 자릿수
     * 가변)에 쓰면 "9" > "10" 처럼 정렬이 어긋난다 — TWO_DAY는 반드시 findLatestRoundId를
     * 쓸 것.
     */
    @Query("select max(r.periodKey) from RankingSnapshot r "
            + "where r.periodType = :periodType and r.scopeType = :scopeType")
    Optional<String> findLatestPeriodKey(@Param("periodType") PeriodType periodType,
                                          @Param("scopeType") ScopeType scopeType);

    /** TWO_DAY 직전 스냅샷(현재 회차보다 <b>날짜가 앞선</b> 회차 중 가장 최근) 회차 id. */
    @Query("select max(r.round.id) from RankingSnapshot r "
            + "where r.periodType = :periodType and r.scopeType = :scopeType and r.round is not null "
            + "and r.round.roundDate = (select max(x.round.roundDate) from RankingSnapshot x "
            + "where x.periodType = :periodType and x.scopeType = :scopeType and x.round is not null "
            + "and x.round.roundDate < (select cur.roundDate from Round cur where cur.id = :roundId))")
    Optional<Long> findPreviousRoundId(@Param("periodType") PeriodType periodType,
                                        @Param("scopeType") ScopeType scopeType,
                                        @Param("roundId") Long roundId);

    /** WEEKLY/MONTHLY 직전 스냅샷의 period_key. findLatestPeriodKey와 같은 이유로 TWO_DAY에는 쓰면 안 된다. */
    @Query("select max(r.periodKey) from RankingSnapshot r "
            + "where r.periodType = :periodType and r.scopeType = :scopeType and r.periodKey < :periodKey")
    Optional<String> findPreviousPeriodKey(@Param("periodType") PeriodType periodType,
                                            @Param("scopeType") ScopeType scopeType,
                                            @Param("periodKey") String periodKey);

    /**
     * 한 스냅샷의 (userId, rank)만 가볍게 가져온다 — rankChange 계산용으로 Map&lt;userId, rank&gt;를 한 번에
     * 만들기 위함(유저별 조회 N+1 방지). TWO_DAY도 period_key = round_id 문자열이라 그대로 쓸 수 있다.
     * (period_type, scope_type, period_key, user_id) 유니크 인덱스(V11)를 탄다.
     */
    @Query("select r.user.id as userId, r.rank as previousRank from RankingSnapshot r "
            + "where r.periodType = :periodType and r.scopeType = :scopeType and r.periodKey = :periodKey")
    List<UserRank> findUserRanksByPeriodKey(@Param("periodType") PeriodType periodType,
                                            @Param("scopeType") ScopeType scopeType,
                                            @Param("periodKey") String periodKey);

    interface UserRank {
        Long getUserId();
        Integer getPreviousRank();
    }

    @Query("select r from RankingSnapshot r join fetch r.user "
            + "where r.periodType = :periodType and r.scopeType = :scopeType and r.periodKey = :periodKey "
            + "order by r.rank asc")
    List<RankingSnapshot> findAllByPeriodTypeAndScopeTypeAndPeriodKeyOrderByRankAsc(
            @Param("periodType") PeriodType periodType, @Param("scopeType") ScopeType scopeType,
            @Param("periodKey") String periodKey);
}
