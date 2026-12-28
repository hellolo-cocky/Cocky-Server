package com.cocky.cockyserver.domain.problem.repository;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProblemRepository extends JpaRepository<Problem, Long> {

    // 아래 search* 쿼리의 keyword는 제목(한국어·일본어) 부분 일치이고, 숫자 문자열이면 problemId 일치 문제도 함께 나온다
    // (cast(p.id as string) = :keyword — 숫자가 아닌 keyword는 id와 절대 같지 않아 제목 검색만 된다).

    List<Problem> findByRoundIdOrderByIdAsc(Long roundId);

    /** 아직 일본어로 옮기지 않은 문제(최신순). 곧 공개될 새 문제가 밀리지 않게 최신 문제부터 번역한다. */
    List<Problem> findByContentJaIsNullOrderByIdDesc(Pageable pageable);

    long countByContentJaIsNull();

    /** 스케줄러가 "문제 0개인 비활성 회차"(전체 실패로 남은 빈 회차) 재사용 여부를 판단할 때 쓴다. */
    boolean existsByRoundId(Long roundId);

    /** 최근 문제 지문을 스케줄러가 pastStatements(중복 검사용)로 쓴다. */
    List<Problem> findTop20ByOrderByCreatedAtDesc();

    /** 같은 주제로 열렸던 회차들의 최근 문제 — 주제가 다시 돌아왔을 때 지난 지문과 겹치는지 비교한다. */
    @Query("select p from Problem p where p.round.topic.id = :topicId order by p.createdAt desc, p.id desc")
    List<Problem> findRecentByTopicId(@Param("topicId") Long topicId, Pageable pageable);

    /**
     * 공개된(openAt이 지난) 회차의 문제 단건 조회 — 목록 쿼리와 같은 공개 기준.
     * 공개 전 문제는 존재하지 않는 문제와 구분되지 않도록 빈 결과로 돌려준다.
     */
    @Query("select p from Problem p where p.id = :id and p.round.openAt <= :now")
    Optional<Problem> findOpenById(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** 공개된(openAt이 지난) 회차의 문제만 최신순으로 조회 — LATEST/POPULAR(폴백) 정렬용. */
    @Query("select p from Problem p where p.round.openAt <= :now "
            + "and (:language is null or p.language = :language) "
            + "and (:difficulty is null or p.difficulty = :difficulty) "
            + "and (:keyword is null or p.title like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
            + "or p.titleJa like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
            + "or cast(p.id as string) = :keyword) "
            + "order by p.createdAt desc, p.id desc")
    Page<Problem> searchOpenOrderByLatest(@Param("now") LocalDateTime now, @Param("language") Language language,
            @Param("difficulty") Difficulty difficulty, @Param("keyword") String keyword, Pageable pageable);

    /**
     * 정답률 정렬용 — 필터는 {@link #searchOpenOrderByLatest}와 같고 페이징 없이 전부(최신순) 가져온다.
     * 정답률은 submission 집계라 DB 정렬 대신 서비스가 배치 집계로 정렬·페이징한다.
     */
    @Query("select p from Problem p where p.round.openAt <= :now "
            + "and (:language is null or p.language = :language) "
            + "and (:difficulty is null or p.difficulty = :difficulty) "
            + "and (:keyword is null or p.title like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
            + "or p.titleJa like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
            + "or cast(p.id as string) = :keyword) "
            + "order by p.createdAt desc, p.id desc")
    List<Problem> searchOpenAll(@Param("now") LocalDateTime now, @Param("language") Language language,
            @Param("difficulty") Difficulty difficulty, @Param("keyword") String keyword);

    /**
     * 공개된 회차의 문제를 난이도 순(EASY→NORMAL→HARD)으로 조회. difficulty는
     * EnumType.STRING으로 저장되어 알파벳순(EASY, HARD, NORMAL)과 ordinal 순서가 달라
     * CASE 식으로 순서값을 직접 매겨 정렬한다.
     */
    @Query("select p from Problem p where p.round.openAt <= :now "
            + "and (:language is null or p.language = :language) "
            + "and (:difficulty is null or p.difficulty = :difficulty) "
            + "and (:keyword is null or p.title like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
            + "or p.titleJa like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
            + "or cast(p.id as string) = :keyword) "
            + "order by case p.difficulty "
            + "when com.cocky.cockyserver.domain.problem.entity.Difficulty.EASY then 0 "
            + "when com.cocky.cockyserver.domain.problem.entity.Difficulty.NORMAL then 1 "
            + "else 2 end asc, p.id desc")
    Page<Problem> searchOpenOrderByDifficulty(@Param("now") LocalDateTime now, @Param("language") Language language,
            @Param("difficulty") Difficulty difficulty, @Param("keyword") String keyword, Pageable pageable);
}
