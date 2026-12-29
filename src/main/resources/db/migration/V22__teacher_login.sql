-- 선생님 로그인 허용. 선생님은 학년·반·번호가 없으므로 NULL을 허용하고 TEACHER 권한을 추가한다.
-- department에는 선생님 소속 부서 코드도 들어간다. PROFESSIONAL_EDUCATION(22자)이 기존 20자를 넘어 늘린다.
ALTER TABLE `user`
    MODIFY COLUMN grade TINYINT NULL,
    MODIFY COLUMN class_no TINYINT NULL,
    MODIFY COLUMN number TINYINT NULL,
    MODIFY COLUMN department VARCHAR(50) NOT NULL,
    MODIFY COLUMN role ENUM ('ADMIN', 'STUDENT', 'TEACHER') NOT NULL DEFAULT 'STUDENT';
