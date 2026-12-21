-- 게시판 1차: 글 작성/목록/상세/삭제. 댓글·조회수·인기 글은 2차.
-- 조회수는 2차에 `ALTER TABLE post ADD COLUMN view_count INT NOT NULL DEFAULT 0`으로 추가하면 된다(기존 행은 0).
-- 삭제는 실제 삭제(soft delete 없음). 작성자는 user FK — 작성자 표시(실명/익명 닉네임)는 조회 시점 user 값으로 결정한다.
CREATE TABLE post
(
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT       NOT NULL,
    category   ENUM ('QUESTION', 'INFO', 'NOTICE') NOT NULL,
    title      VARCHAR(200) NOT NULL,
    content    TEXT         NOT NULL,
    created_at DATETIME     NOT NULL,
    CONSTRAINT fk_post_user FOREIGN KEY (user_id) REFERENCES `user` (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- 목록은 (category 필터 +) id 내림차순(최신순) 조회.
CREATE INDEX idx_post_category_id ON post (category, id);
