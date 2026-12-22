package com.cocky.cockyserver.domain.post.dto;

import com.cocky.cockyserver.domain.post.entity.Post;

/**
 * 작성자 표시 규칙. 글을 쓸 때 저장해 둔 익명 여부({@link Post#isAnonymous()})를 따른다 — 익명이면 익명 닉네임,
 * 아니면 실명. 조회 시점의 익명 모드는 보지 않으므로 나중에 익명 모드를 꺼도 예전 익명 글은 계속 익명이다.
 * 익명 닉네임은 최초 생성 후 고정이라 글을 쓴 뒤에도 같은 값이다.
 */
final class PostAuthor {

    private PostAuthor() {
    }

    static String displayName(Post post) {
        return post.isAnonymous() ? post.getUser().getAnonymousNickname() : post.getUser().getName();
    }
}
