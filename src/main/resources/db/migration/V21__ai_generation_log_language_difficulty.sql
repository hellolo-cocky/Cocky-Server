-- 실패 로그에서 "어떤 언어·난이도 문제가 실패했는지" 바로 볼 수 있게 한다.
-- 기존 행은 NULL로 남는다(과거 기록은 sequence_no 순서로만 추정 가능).
ALTER TABLE ai_generation_log
    ADD COLUMN language VARCHAR(10) NULL,
    ADD COLUMN difficulty VARCHAR(10) NULL;
