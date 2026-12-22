-- 기기별 refresh token. 사용자당 여러 개(최대 5개)를 두고, 원문이 아니라 SHA-256 해시만 저장한다.
CREATE TABLE refresh_token (
    id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT      NOT NULL,
    token_hash CHAR(64)    NOT NULL,
    expires_at DATETIME    NOT NULL,
    created_at DATETIME    NOT NULL,
    CONSTRAINT uk_refresh_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_token_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
);

CREATE INDEX idx_refresh_token_user ON refresh_token (user_id);
CREATE INDEX idx_refresh_token_expires ON refresh_token (expires_at);

-- 예전 user.refresh_token에는 토큰 원문이 들어 있다. 더 이상 쓰지 않으므로 값을 비운다(컬럼은 유지).
-- 배포 후 기존 로그인은 한 번 만료되어 다시 로그인해야 한다.
UPDATE `user` SET refresh_token = NULL WHERE refresh_token IS NOT NULL;
