package com.cocky.cockyserver.domain.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** refresh token 원문 → SHA-256 해시(소문자 hex 64자). */
final class RefreshTokenHasher {

    private RefreshTokenHasher() {
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }

    /** 길이·내용에 따라 걸리는 시간이 달라지지 않도록 {@link MessageDigest#isEqual}로 비교한다. */
    static boolean matches(String storedHash, String token) {
        return MessageDigest.isEqual(
                storedHash.getBytes(StandardCharsets.UTF_8), hash(token).getBytes(StandardCharsets.UTF_8));
    }
}
