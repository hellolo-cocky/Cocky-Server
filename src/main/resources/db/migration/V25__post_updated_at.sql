-- 게시글 수정 시각. 기존 글은 작성 시각으로 채운다.
ALTER TABLE post ADD COLUMN updated_at DATETIME NULL;
UPDATE post SET updated_at = created_at;
ALTER TABLE post MODIFY COLUMN updated_at DATETIME NOT NULL;
