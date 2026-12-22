-- topic.topic_order에 유니크 제약. 같은 순번이 두 개 들어가면 findByTopicOrder()가
-- IncorrectResultSizeDataAccessException을 던져 그날 회차 생성과 /topics/next가 실패하므로 DB에서 막는다.
-- 운영 DB에 같은 topic_order가 이미 있으면 이 마이그레이션이 실패해 서버가 켜지지 않는다.

ALTER TABLE topic
    ADD CONSTRAINT uk_topic_order UNIQUE (topic_order);
