-- 컴파일 에러 메시지(컴파일 에러일 때만, 최대 4,000자)와 통과/전체 테스트 개수. 예전 제출은 NULL.
ALTER TABLE submission
    ADD COLUMN compile_output VARCHAR(4000) NULL,
    ADD COLUMN passed_count   INT NULL,
    ADD COLUMN total_count    INT NULL;
