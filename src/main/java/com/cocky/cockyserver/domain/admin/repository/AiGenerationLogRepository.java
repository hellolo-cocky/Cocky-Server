package com.cocky.cockyserver.domain.admin.repository;

import com.cocky.cockyserver.domain.admin.entity.AiGenerationLog;
import com.cocky.cockyserver.domain.admin.entity.GenerationStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiGenerationLogRepository extends JpaRepository<AiGenerationLog, Long> {

    /** 최근 성공 로그의 subtype만 뽑아 스케줄러가 pastTypes(중복 방지 힌트)로 쓴다. */
    List<AiGenerationLog> findTop30BySubtypeIsNotNullOrderByCreatedAtDesc();

    /** 같은 주제로 열렸던 모든 회차의 세부 유형 — 주제가 8~9일마다 돌아올 때 지난번과 같은 유형을 피하려는 용도. */
    @org.springframework.data.jpa.repository.Query(
            "select distinct l.subtype from AiGenerationLog l where l.round.topic.id = :topicId and l.subtype is not null")
    List<String> findSubtypesByTopicId(@org.springframework.data.repository.query.Param("topicId") Long topicId);

    /** 빠진 문제를 채울 때 같은 회차의 세부 유형(subtype)을 그대로 이어 쓰려고 조회한다. */
    java.util.Optional<AiGenerationLog> findFirstByRoundIdAndSubtypeIsNotNullOrderByIdAsc(Long roundId);

    /** 실패 로그 페이지 조회(필터 없음). 회차는 응답에 쓰므로 함께 가져온다. */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "round")
    org.springframework.data.domain.Page<AiGenerationLog> findByStatus(
            GenerationStatus status, org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "round")
    org.springframework.data.domain.Page<AiGenerationLog> findByStatusAndRoundId(
            GenerationStatus status, Long roundId, org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "round")
    org.springframework.data.domain.Page<AiGenerationLog> findByStatusAndRoundRoundDate(
            GenerationStatus status, java.time.LocalDate roundDate, org.springframework.data.domain.Pageable pageable);

    /** 관리자 화면에 노출할 최근 실패 로그. */
    List<AiGenerationLog> findTop50ByStatusOrderByCreatedAtDesc(GenerationStatus status);
}
