package com.cocky.cockyserver.domain.ranking.dto;

import com.cocky.cockyserver.domain.ranking.entity.RankingSnapshot;
import com.cocky.cockyserver.domain.user.entity.User;
import java.math.BigDecimal;

/**
 * rankChange = 직전 동일 기간 스냅샷 순위 - 현재 순위(양수면 상승). 직전 스냅샷에 없던 유저이거나 직전
 * 스냅샷 자체가 없으면 null(프론트에서 NEW 표시). solvedCount = 해당 기간에 AC를 받은 distinct 문제 수.
 * isMe = 요청한 사용자 본인의 행(컨트롤러가 채운다). 서비스·캐시가 만든 값은 항상 false.
 */
public record RankingEntryResponse(Integer rank, Long userId, String nickname, BigDecimal score,
                                   Integer rankChange, long solvedCount, boolean isMe) {

    /** 요청한 사용자 본인의 행인지 표시한 복사본. userId는 프론트 전환이 끝날 때까지 그대로 둔다. */
    public RankingEntryResponse withIsMe(Long viewerId) {
        return new RankingEntryResponse(rank, userId, nickname, score, rankChange, solvedCount,
                viewerId != null && viewerId.equals(userId));
    }

    /**
     * 이름 자체는 스냅샷에 저장돼 있지 않고 {@code snapshot.getUser()}로 읽지만, <b>익명 여부는 스냅샷을 만들 때의
     * 값</b>({@code ranking_snapshot.is_anonymous})을 쓴다. 실시간 랭킹({@link #of})은 현재 값을 쓴다.
     *
     * <p>익명 여부는 사용자 기본값(제출 단위 값이 아님)을 쓴다 — submission.isAnonymous()
     * (제출별 덮어쓰기)로 바꾸고 싶어도 구조상 불가능하다: ranking_snapshot은 특정 submission을
     * 참조하지 않고 {@code UserScoreAggregate}(여러 제출의 점수 합)로만 만들어지고, TWO_DAY조차
     * 한 라운드의 문제 9개 제출을 합산한 결과라 "이 스냅샷 = 이 제출 하나"로 대응시킬 수 없다
     * (WEEKLY/MONTHLY는 여러 라운드에 걸쳐 더 심하다). 제출별 익명이 랭킹 이름에 반영되려면
     * ranking_snapshot 자체가 submission 단위로 재설계돼야 하므로 지금은 현행 유지 + 백로그.
     * (toggle API가 항상 nickname을 먼저 채운 뒤 anonymousDefault를 켜므로
     * isAnonymousDefault=true인데 anonymousNickname이 null인 상태는 정상 경로에서 발생하지 않는다.)
     */
    public static RankingEntryResponse from(RankingSnapshot snapshot, Integer previousRank, long solvedCount) {
        // 스냅샷은 만들 때의 익명 여부를 따른다(이후 익명 모드를 바꿔도 지난 랭킹은 그대로).
        User user = snapshot.getUser();
        String nickname = snapshot.isAnonymous() ? user.getAnonymousNickname() : user.getName();
        Integer rankChange = previousRank == null ? null : previousRank - snapshot.getRank();
        return new RankingEntryResponse(snapshot.getRank(), user.getId(), nickname, snapshot.getScore(), rankChange,
                solvedCount, false);
    }

    /** 스냅샷 없이 집계 결과만 있는 진행 중 기간(실시간 랭킹)용. 이름·익명·rankChange 규칙은 {@link #from}과 같다. */
    public static RankingEntryResponse of(User user, int rank, BigDecimal score, Integer previousRank,
                                          long solvedCount) {
        String nickname = user.isAnonymousDefault() ? user.getAnonymousNickname() : user.getName();
        Integer rankChange = previousRank == null ? null : previousRank - rank;
        return new RankingEntryResponse(rank, user.getId(), nickname, score, rankChange, solvedCount, false);
    }
}
