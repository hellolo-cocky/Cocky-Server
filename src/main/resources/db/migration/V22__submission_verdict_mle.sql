-- 메모리 초과(MLE) verdict 추가. 기존 값과 순서는 그대로 두고 끝에 붙인다.
ALTER TABLE submission
    MODIFY COLUMN verdict ENUM ('AC', 'WA', 'TLE', 'RE', 'CE', 'PENDING', 'MLE') NOT NULL DEFAULT 'PENDING';
