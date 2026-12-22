package com.cocky.cockyserver.global.security;

import com.cocky.cockyserver.domain.user.entity.Role;

/**
 * 인증된 요청의 principal. 컨트롤러에서 {@code @AuthenticationPrincipal UserPrincipal}로 꺼낸다.
 * sessionId는 access 토큰의 로그인 세션(기기) id이고, 세션 도입 전에 발급된 토큰이면 null이다.
 */
public record UserPrincipal(Long userId, Role role, Long sessionId) {

    public UserPrincipal(Long userId, Role role) {
        this(userId, role, null);
    }
}
