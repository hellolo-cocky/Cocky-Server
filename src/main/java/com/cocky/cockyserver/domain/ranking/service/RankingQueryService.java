package com.cocky.cockyserver.domain.ranking.service;

import com.cocky.cockyserver.domain.ranking.dto.RankingEntryResponse;
import com.cocky.cockyserver.domain.ranking.dto.RankingView;
import com.cocky.cockyserver.domain.ranking.entity.RankingSnapshot;
import com.cocky.cockyserver.domain.ranking.entity.ScopeType;
import com.cocky.cockyserver.domain.ranking.exception.UnsupportedRankingCombinationException;
import com.cocky.cockyserver.domain.ranking.repository.RankingSnapshotRepository;
import com.cocky.cockyserver.domain.ranking.repository.RankingSnapshotRepository.UserRank;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.round.repository.RoundRepository;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.UserScoreAggregate;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.UserSolvedCount;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import com.cocky.cockyserver.global.entity.PeriodType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RankingQueryService {

    private static final Set<PeriodType> SUPPORTED_PERIOD_TYPES =
            Set.of(PeriodType.TWO_DAY, PeriodType.WEEKLY, PeriodType.MONTHLY);
    private static final ScopeType SUPPORTED_SCOPE_TYPE = ScopeType.SCHOOL;

    private final RankingSnapshotRepository rankingSnapshotRepository;
    private final SubmissionRepository submissionRepository;
    private final RoundRepository roundRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /**
     * GRADE/CLASS_VS_CLASS/WITHIN_CLASS 등 아직 배치가 생성하지 않는 scope는 400(지원
     * 안 함)으로 구분한다. 진행 중인 기간은 실시간 집계(비어 있어도 그대로 반환), 진행 중인 기간이 없을 때만 가장 최근 마감 스냅샷을 돌려주고,
     * 진행 중인 기간이 없는데 스냅샷도 없으면(첫 배치 전) 빈 목록(200)이다.
     */
    @Transactional(readOnly = true)
    public List<RankingEntryResponse> getRanking(PeriodType periodType, ScopeType scopeType) {
        return getRankingView(periodType, scopeType).entries();
    }

    /** {@link #getRanking}과 같되 어느 기간의 랭킹인지(live·회차·기간·계산 시각)도 함께 돌려준다. */
    @Transactional(readOnly = true)
    public RankingView getRankingView(PeriodType periodType, ScopeType scopeType) {
        if (!SUPPORTED_PERIOD_TYPES.contains(periodType) || scopeType != SUPPORTED_SCOPE_TYPE) {
            throw new UnsupportedRankingCombinationException(
                    "아직 지원하지 않는 조합입니다: period=" + periodType + ", scope=" + scopeType);
        }

        // 진행 중인 기간(열려 있는 회차 / 이번 주 월~토 / 이번 달)은 스냅샷이 아직 없으므로 submission에서 바로 집계한다.
        // 진행 중인 기간이 있으면 집계가 비어도 그대로 빈 목록이다(지난 스냅샷으로 대체하지 않는다).
        // 진행 중인 기간이 아예 없을 때만 가장 최근 마감 스냅샷을 보여준다.
        Optional<RankingView> live = getLiveRanking(periodType, scopeType);
        if (live.isPresent()) {
            return live.get();
        }

        List<RankingSnapshot> current;
        Map<Long, Integer> previousRanks;
        Map<Long, Long> solvedCounts;

        if (periodType == PeriodType.TWO_DAY) {
            Optional<Long> latest = rankingSnapshotRepository.findLatestRoundId(periodType, scopeType);
            if (latest.isEmpty()) {
                return RankingView.empty();
            }
            Long latestRoundId = latest.get();

            current = rankingSnapshotRepository
                    .findAllByPeriodTypeAndScopeTypeAndRoundIdOrderByRankAsc(periodType, scopeType, latestRoundId);
            // TWO_DAY의 period_key는 round_id 문자열이라 직전 라운드 id를 그대로 키로 쓴다.
            previousRanks = rankingSnapshotRepository.findPreviousRoundId(periodType, scopeType, latestRoundId)
                    .map(previousRoundId -> loadRanks(periodType, scopeType, String.valueOf(previousRoundId)))
                    .orElse(Map.of());
            solvedCounts = toSolvedCountMap(
                    submissionRepository.countSolvedProblemsByUserForRound(latestRoundId));
        } else {
            // WEEKLY/MONTHLY는 round_id가 없으므로 period_key(문자열)로 최신 스냅샷을 찾는다.
            // period_key는 자릿수가 일정한 ISO 날짜 문자열이라 문자열 MAX가 곧 최신값이다
            // (round_id 문자열인 TWO_DAY에는 이 메서드를 쓰면 안 됨 — findLatestPeriodKey 주석 참고).
            Optional<String> latest = rankingSnapshotRepository.findLatestPeriodKey(periodType, scopeType);
            if (latest.isEmpty()) {
                return RankingView.empty();
            }
            String latestPeriodKey = latest.get();

            current = rankingSnapshotRepository
                    .findAllByPeriodTypeAndScopeTypeAndPeriodKeyOrderByRankAsc(periodType, scopeType, latestPeriodKey);
            previousRanks = rankingSnapshotRepository.findPreviousPeriodKey(periodType, scopeType, latestPeriodKey)
                    .map(previousKey -> loadRanks(periodType, scopeType, previousKey))
                    .orElse(Map.of());
            // 같은 period_key 스냅샷은 periodStart/End가 전부 같으므로 첫 행 값을 쓴다(최신 키가 있으니 비어 있지 않다).
            RankingSnapshot first = current.get(0);
            solvedCounts = toSolvedCountMap(submissionRepository.countSolvedProblemsByUserForPeriod(
                    first.getPeriodStart(), first.getPeriodEnd()));
        }

        List<RankingEntryResponse> entries = current.stream()
                .map(snapshot -> {
                    Long userId = snapshot.getUser().getId();
                    return RankingEntryResponse.from(snapshot, previousRanks.get(userId),
                            solvedCounts.getOrDefault(userId, 0L));
                })
                .toList();
        if (current.isEmpty()) {
            return RankingView.empty();
        }
        RankingSnapshot first = current.get(0);
        Round round = first.getRound();
        return new RankingView(entries, false,
                round == null ? null : round.getId(), round == null ? null : round.getRoundDate(),
                first.getPeriodStart(), first.getPeriodEnd(), first.getCalculatedAt());
    }

    /**
     * 진행 중인 기간의 실시간 랭킹. 점수 규칙은 스냅샷 배치와 같은 쿼리(마지막 제출만, PENDING 제외)를 재사용하고,
     * 순위는 배치와 같은 표준 경쟁 순위(1,2,2,4)다. rankChange는 가장 최근에 마감된 스냅샷 대비다.
     * 진행 중인 기간이 없으면(회차 없는 시간, 일요일의 주간) Optional.empty() — 호출부가 스냅샷으로 넘어간다.
     * 진행 중인 기간이 있으면 집계가 비어도 빈 목록을 담아 돌려준다.
     */
    private Optional<RankingView> getLiveRanking(PeriodType periodType, ScopeType scopeType) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<UserScoreAggregate> aggregates;
        Map<Long, Long> solvedCounts;
        Map<Long, Integer> previousRanks;
        Long liveRoundId = null;
        LocalDate liveRoundDate = null;
        LocalDate livePeriodStart = null;
        LocalDate livePeriodEnd = null;

        if (periodType == PeriodType.TWO_DAY) {
            Optional<Round> currentRound =
                    roundRepository.findOpenRound(now);
            if (currentRound.isEmpty()) {
                return Optional.empty();
            }
            Long roundId = currentRound.get().getId();
            liveRoundId = roundId;
            liveRoundDate = currentRound.get().getRoundDate();
            aggregates = submissionRepository.aggregateLatestScoreByUserForRound(roundId);
            solvedCounts = toSolvedCountMap(submissionRepository.countSolvedProblemsByUserForRound(roundId));
            previousRanks = rankingSnapshotRepository.findLatestRoundId(periodType, scopeType)
                    .filter(snapshotRoundId -> !snapshotRoundId.equals(roundId))
                    .map(snapshotRoundId -> loadRanks(periodType, scopeType, String.valueOf(snapshotRoundId)))
                    .orElse(Map.of());
        } else {
            LocalDate today = now.toLocalDate();
            LocalDate start;
            LocalDate end;
            if (periodType == PeriodType.WEEKLY) {
                if (today.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    return Optional.empty(); // 일요일은 출제가 없고 그 주 스냅샷이 막 생성된 시점이다.
                }
                start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                end = start.plusDays(5);
            } else {
                start = today.withDayOfMonth(1);
                end = today.with(TemporalAdjusters.lastDayOfMonth());
            }
            livePeriodStart = start;
            livePeriodEnd = end;
            aggregates = submissionRepository.aggregateLatestScoreByUserForPeriod(start, end);
            solvedCounts = toSolvedCountMap(submissionRepository.countSolvedProblemsByUserForPeriod(start, end));
            String currentKey = start.toString();
            previousRanks = rankingSnapshotRepository.findLatestPeriodKey(periodType, scopeType)
                    .filter(snapshotKey -> !snapshotKey.equals(currentKey))
                    .map(snapshotKey -> loadRanks(periodType, scopeType, snapshotKey))
                    .orElse(Map.of());
        }
        return Optional.of(new RankingView(toLiveEntries(aggregates, previousRanks, solvedCounts), true,
                liveRoundId, liveRoundDate, livePeriodStart, livePeriodEnd, null));
    }

    /** aggregates는 쿼리가 (점수 DESC, userId ASC)로 정렬해 준다는 전제 — RankingBatchService와 같은 가정이다. */
    private List<RankingEntryResponse> toLiveEntries(List<UserScoreAggregate> aggregates,
                                                     Map<Long, Integer> previousRanks,
                                                     Map<Long, Long> solvedCounts) {
        if (aggregates.isEmpty()) {
            return List.of();
        }
        Map<Long, User> usersById = userRepository
                .findAllById(aggregates.stream().map(UserScoreAggregate::getUserId).toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        List<RankingEntryResponse> entries = new ArrayList<>(aggregates.size());
        int rank = 0;
        BigDecimal previousScore = null;
        for (int i = 0; i < aggregates.size(); i++) {
            UserScoreAggregate aggregate = aggregates.get(i);
            BigDecimal score = aggregate.getTotalScore();
            if (previousScore == null || score.compareTo(previousScore) != 0) {
                rank = i + 1;
            }
            previousScore = score;
            User user = usersById.get(aggregate.getUserId());
            if (user == null) {
                continue;
            }
            entries.add(RankingEntryResponse.of(user, rank, score, previousRanks.get(user.getId()),
                    solvedCounts.getOrDefault(user.getId(), 0L)));
        }
        return entries;
    }

    /** 직전 스냅샷 전체를 한 번에 Map<userId, rank>로 — 유저별 조회(N+1)를 하지 않는다. */
    private Map<Long, Integer> loadRanks(PeriodType periodType, ScopeType scopeType, String periodKey) {
        return rankingSnapshotRepository.findUserRanksByPeriodKey(periodType, scopeType, periodKey).stream()
                .collect(Collectors.toMap(UserRank::getUserId, UserRank::getPreviousRank));
    }

    private Map<Long, Long> toSolvedCountMap(List<UserSolvedCount> rows) {
        return rows.stream().collect(Collectors.toMap(UserSolvedCount::getUserId, UserSolvedCount::getSolvedCount));
    }
}
