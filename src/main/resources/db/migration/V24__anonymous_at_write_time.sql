-- 익명 여부를 "쓴 시점" 값으로 고정한다. 이전에는 조회할 때의 user.is_anonymous_default를 따라가서
-- 익명 모드를 끄면 예전 글·랭킹에 실명이 드러났다.
-- 기존 행은 작성자의 현재 값으로 채운다(그 시점 값은 남아 있지 않다).
ALTER TABLE post ADD COLUMN is_anonymous TINYINT(1) NOT NULL DEFAULT 0;
UPDATE post p JOIN `user` u ON u.id = p.user_id SET p.is_anonymous = u.is_anonymous_default;

ALTER TABLE ranking_snapshot ADD COLUMN is_anonymous TINYINT(1) NOT NULL DEFAULT 0;
UPDATE ranking_snapshot r JOIN `user` u ON u.id = r.user_id SET r.is_anonymous = u.is_anonymous_default;
