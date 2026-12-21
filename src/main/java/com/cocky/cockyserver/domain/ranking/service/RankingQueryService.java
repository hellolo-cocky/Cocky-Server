package com.cocky.cockyserver.domain.ranking.service;

import com.cocky.cockyserver.domain.ranking.dto.RankingEntryResponse;
import com.cocky.cockyserver.domain.ranking.entity.RankingSnapshot;
import com.cocky.cockyserver.domain.ranking.entity.ScopeType;
import com.cocky.cockyserver.domain.ranking.exception.UnsupportedRankingCombinationException;
import com.cocky.cockyserver.domain.ranking.repository.RankingSnapshotRepository;
import com.cocky.cockyserver.domain.ranking.repository.RankingSnapshotRepository.UserRank;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.UserSolvedCount;
import com.cocky.cockyserver.global.entity.PeriodType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

    /**
     * GRADE/CLASS_VS_CLASS/WITHIN_CLASS 등 아직 배치가 생성하지 않는 scope는 400(지원
     * 안 함)으로 구분한다. 지원 조합인데 아직 스냅샷이 없으면(첫 배치 전) 빈 목록을 돌려준다(200).
     */
    @Transactional(readOnly = true)
    public List<RankingEntryResponse> getRanking(PeriodType periodType, ScopeType scopeType) {
        if (!SUPPORTED_PERIOD_TYPES.contains(periodType) || scopeType != SUPPORTED_SCOPE_TYPE) {
            throw new UnsupportedRankingCombinationException(
                    "아직 지원하지 않는 조합입니다: period=" + periodType + ", scope=" + scopeType);
        }

        List<RankingSnapshot> current;
        Map<Long, Integer> previousRanks;
        Map<Long, Long> solvedCounts;

        if (periodType == PeriodType.TWO_DAY) {
            Optional<Long> latest = rankingSnapshotRepository.findLatestRoundId(periodType, scopeType);
            if (latest.isEmpty()) {
                return List.of();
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
                return List.of();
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

        return current.stream()
                .map(snapshot -> {
                    Long userId = snapshot.getUser().getId();
                    return RankingEntryResponse.from(snapshot, previousRanks.get(userId),
                            solvedCounts.getOrDefault(userId, 0L));
                })
                .toList();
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
