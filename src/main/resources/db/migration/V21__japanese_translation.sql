-- 일본어 번역. 번역 전이거나 번역에 실패하면 NULL이고, 그동안은 한국어 원문을 내려준다.
ALTER TABLE problem
    ADD COLUMN title_ja   VARCHAR(200) NULL,
    ADD COLUMN content_ja TEXT NULL;

ALTER TABLE submission
    ADD COLUMN feedback_comment_ja TEXT NULL;
