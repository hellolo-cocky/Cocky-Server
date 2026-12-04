-- 내 풀이 기록을 문제별로 거르는 조회(WHERE user_id = ? AND problem_id = ? [AND submitted_at 범위]
-- ORDER BY submitted_at DESC)용 복합 인덱스. problemId 없는 조회는 V14의 (user_id, submitted_at)이 맡는다.
-- 선두 (user_id, problem_id)는 is_latest 갱신(markPreviousNotLatest)의 WHERE 조건과도 일치한다.
CREATE INDEX idx_submission_user_problem_submitted_at
    ON submission (user_id, problem_id, submitted_at);
