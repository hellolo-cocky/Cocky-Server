-- 문제 상세 통계(WHERE problem_id = ? AND verdict <> 'PENDING', COUNT(DISTINCT user_id) / AC 유저 수)용
-- 커버링 인덱스. 집계에 필요한 컬럼이 전부 인덱스에 있어 테이블 본문(code TEXT 등)을 읽지 않는다.
-- 버전 주의: V15는 feat/submission-filter 브랜치가 쓰고 있어 V16으로 잡았다(그 브랜치가 먼저 머지돼야 함).
CREATE INDEX idx_submission_problem_user_verdict
    ON submission (problem_id, user_id, verdict);
