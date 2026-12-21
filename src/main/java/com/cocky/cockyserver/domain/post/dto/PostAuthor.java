package com.cocky.cockyserver.domain.post.dto;

import com.cocky.cockyserver.domain.user.entity.User;

/**
 * 작성자 표시 규칙. 랭킹({@code RankingEntryResponse.from})과 같이 조회 시점 user의
 * is_anonymous_default를 따른다 — 익명이면 익명 닉네임, 아니면 실명. 글 단위 익명 값은 두지 않는다
 * (요청 스펙에 없음). 토글 API가 닉네임을 먼저 채운 뒤 기본값을 켜므로 익명인데 닉네임이 null인
 * 상태는 정상 경로에서 발생하지 않는다.
 */
final class PostAuthor {

    private PostAuthor() {
    }

    static String displayName(User user) {
        return user.isAnonymousDefault() ? user.getAnonymousNickname() : user.getName();
    }
}
