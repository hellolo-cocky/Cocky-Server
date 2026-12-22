-- PeriodType.TWO_DAY → ROUND. 회차가 2일 주기에서 매일로 바뀌어 이름이 맞지 않았다.
-- 먼저 ROUND를 추가한 ENUM으로 넓히고, 기존 행을 바꾼 뒤, TWO_DAY를 뺀다.
ALTER TABLE ranking_snapshot
    MODIFY COLUMN period_type ENUM ('TWO_DAY', 'ROUND', 'WEEKLY', 'MONTHLY') NOT NULL;
UPDATE ranking_snapshot SET period_type = 'ROUND' WHERE period_type = 'TWO_DAY';
ALTER TABLE ranking_snapshot
    MODIFY COLUMN period_type ENUM ('ROUND', 'WEEKLY', 'MONTHLY') NOT NULL;

ALTER TABLE feedback
    MODIFY COLUMN period_type ENUM ('TWO_DAY', 'ROUND', 'WEEKLY', 'MONTHLY') NOT NULL;
UPDATE feedback SET period_type = 'ROUND' WHERE period_type = 'TWO_DAY';
ALTER TABLE feedback
    MODIFY COLUMN period_type ENUM ('ROUND', 'WEEKLY', 'MONTHLY') NOT NULL;
