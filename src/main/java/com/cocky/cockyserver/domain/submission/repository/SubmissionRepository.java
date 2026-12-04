package com.cocky.cockyserver.domain.submission.repository;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {

    /**
     * 내 풀이 기록 목록. 문제 제목·난이도까지 join 한 번으로 프로젝션해 가져온다 — 엔티티를 읽고
     * DTO 변환 시 {@code problem}을 건드리면 제출마다 problem 조회가 나가는 N+1이 된다.
     * 정렬은 쿼리에 고정(최신순, 동시각이면 id 역순)하고 호출부는 정렬 없는 Pageable만 넘긴다.
     * PENDING도 기록에는 그대로 보여준다(오답 집계의 PENDING 제외 규칙과 별개).
     *
     * <p>필터(from/to/problemId)는 전부 optional — null이면 해당 조건을 건너뛴다({@code :x is null or ...}).
     * 기간은 submittedAt 기준 [from, to) 반개구간. 조합별로 메서드를 나누지 않고 쿼리 하나로 처리하며,
     * MySQL Connector/J 기본값(클라이언트 측 prepared statement)에서는 값이 리터럴로 들어가 옵티마이저가
     * {@code NULL IS NULL}을 상수로 접어 V14/V15 인덱스를 그대로 탄다.
     */
    @Query(value = "select s.id as submissionId, p.id as problemId, p.title as problemTitle, "
            + "p.difficulty as difficulty, s.language as language, s.verdict as verdict, s.score as score, "
            + "s.timeScore as timeScore, s.readabilityScore as readabilityScore, "
            + "s.originalityScore as originalityScore, s.submittedAt as submittedAt "
            + "from Submission s join s.problem p where s.user.id = :userId "
            + "and (:from is null or s.submittedAt >= :from) "
            + "and (:to is null or s.submittedAt < :to) "
            + "and (:problemId is null or p.id = :problemId) "
            + "order by s.submittedAt desc, s.id desc",
            countQuery = "select count(s) from Submission s where s.user.id = :userId "
                    + "and (:from is null or s.submittedAt >= :from) "
                    + "and (:to is null or s.submittedAt < :to) "
                    + "and (:problemId is null or s.problem.id = :problemId)")
    Page<SubmissionHistoryRow> findHistoryByUserId(@Param("userId") Long userId,
                                                   @Param("from") LocalDateTime from,
                                                   @Param("to") LocalDateTime to,
                                                   @Param("problemId") Long problemId,
                                                   Pageable pageable);

    /**
     * 본인 제출 상세. 소유자 조건을 쿼리에 넣어 "없는 제출"과 "남의 제출"을 구분할 수 없게 한다
     * (존재 여부 노출 방지 — 둘 다 빈 결과). problem은 fetch join으로 한 번에 가져온다.
     */
    @Query("select s from Submission s join fetch s.problem "
            + "where s.id = :submissionId and s.user.id = :userId")
    Optional<Submission> findDetailByIdAndUserId(
            @Param("submissionId") Long submissionId, @Param("userId") Long userId);

    Optional<Submission> findByIdAndUserId(Long id, Long userId);

    interface SubmissionHistoryRow {
        Long getSubmissionId();
        Long getProblemId();
        String getProblemTitle();
        Difficulty getDifficulty();
        Language getLanguage();
        Verdict getVerdict();
        BigDecimal getScore();
        BigDecimal getTimeScore();
        BigDecimal getReadabilityScore();
        BigDecimal getOriginalityScore();
        LocalDateTime getSubmittedAt();
    }

    /**
     * 같은 (user, problem)의 기존 is_latest=true 제출을 전부 false로 뒤집는다. 조회 후
     * forEach로 하나씩 바꾸는 대신 벌크 UPDATE 한 방으로 처리해 읽기-쓰기 갭의 경쟁상태를
     * 줄인다. 완전한 방어(동시 제출 직렬화)는 DB unique index로 별도 처리할 예정(백로그).
     */
    @Modifying
    @Query("update Submission s set s.latest = false "
            + "where s.user.id = :userId and s.problem.id = :problemId and s.latest = true")
    int markPreviousNotLatest(@Param("userId") Long userId, @Param("problemId") Long problemId);

    /**
     * 유저별 "해당 라운드 문제당 마지막 제출"(is_latest=true)의 score 합산. 랭킹 배치가
     * 직전 마감 라운드(9문제) 점수만 집계할 때 사용한다 — 과거 재제출은 is_latest=false로
     * 이미 걸러져 있으므로 별도 MAX(id) 서브쿼리가 필요 없다. 동점자 처리를 위해 점수
     * 내림차순 정렬 시 유저 id 오름차순으로 tie-break한다.
     */
    @Query("select s.user.id as userId, sum(s.score) as totalScore "
            + "from Submission s where s.latest = true and s.problem.round.id = :roundId "
            + "group by s.user.id "
            + "order by sum(s.score) desc, s.user.id asc")
    List<UserScoreAggregate> aggregateLatestScoreByUserForRound(@Param("roundId") Long roundId);

    /**
     * 유저별 "기간 내(round_date 기준) 마지막 제출"(is_latest=true)의 score 합산. WEEKLY/
     * MONTHLY 랭킹 배치가 여러 라운드에 걸친 점수를 한번에 집계할 때 사용한다.
     */
    @Query("select s.user.id as userId, sum(s.score) as totalScore "
            + "from Submission s where s.latest = true "
            + "and s.problem.round.roundDate between :start and :end "
            + "group by s.user.id "
            + "order by sum(s.score) desc, s.user.id asc")
    List<UserScoreAggregate> aggregateLatestScoreByUserForPeriod(
            @Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 문제 상세 통계. 제출 수·정답 유저 수·시도 유저 수를 집계 한 번으로 뽑는다. PENDING(채점 미완료)은
     * 제출 수·시도자 어느 쪽에도 넣지 않는다. 정답 유저는 같은 유저가 여러 번 AC여도 1명(distinct).
     * 제출이 0건이어도 집계 함수라 결과 행은 항상 1개(전부 0)다.
     */
    @Query("select count(s) as submissionCount, "
            + "count(distinct case when s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC "
            + "then s.user.id end) as acceptedUserCount, "
            + "count(distinct s.user.id) as attemptedUserCount "
            + "from Submission s where s.problem.id = :problemId "
            + "and s.verdict <> com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING")
    ProblemSubmissionStats aggregateStatsByProblemId(@Param("problemId") Long problemId);

    interface ProblemSubmissionStats {
        Long getSubmissionCount();
        Long getAcceptedUserCount();
        Long getAttemptedUserCount();
    }

    /**
     * 랭킹 응답의 solvedCount. 해당 라운드 문제 중 마지막 제출(is_latest)이 AC인 문제 수(distinct problem).
     * 점수 집계(aggregateLatestScoreByUserForRound)와 같은 기준이다 — 정답 후 오답을 재제출하면 점수가
     * 0이 되므로 해결 수에서도 뺀다. (is_latest는 (user, problem)당 1건이라 distinct는 방어용이다.)
     */
    @Query("select s.user.id as userId, count(distinct s.problem.id) as solvedCount "
            + "from Submission s where s.latest = true "
            + "and s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC "
            + "and s.problem.round.id = :roundId "
            + "group by s.user.id")
    List<UserSolvedCount> countSolvedProblemsByUserForRound(@Param("roundId") Long roundId);

    /** WEEKLY/MONTHLY용 — 점수 집계(aggregateLatestScoreByUserForPeriod)와 같은 round_date 기간·is_latest 기준. */
    @Query("select s.user.id as userId, count(distinct s.problem.id) as solvedCount "
            + "from Submission s where s.latest = true "
            + "and s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC "
            + "and s.problem.round.roundDate between :start and :end "
            + "group by s.user.id")
    List<UserSolvedCount> countSolvedProblemsByUserForPeriod(
            @Param("start") LocalDate start, @Param("end") LocalDate end);

    interface UserSolvedCount {
        Long getUserId();
        Long getSolvedCount();
    }

    interface UserScoreAggregate {
        Long getUserId();
        BigDecimal getTotalScore();
    }

    /**
     * 기간 피드백({@code PeriodStats}) 집계 쿼리 3종. 전부 제출 전체(AC 여부 무관) 기준이며
     * verdict별 오답 집계만 AC를 제외한다 — 세 쿼리를 하나로 합치지 않고 목적별로 분리했다
     * (데모 규모라 가독성이 우선, Object[] 대신 인터페이스 projection으로 매핑).
     */
    @Query("select s.language as language, count(s) as count "
            + "from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :start and s.submittedAt < :end "
            + "group by s.language")
    List<LanguageCount> aggregateLanguageCountsByUserAndPeriod(
            @Param("userId") Long userId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("select s.problem.difficulty as difficulty, count(s) as count "
            + "from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :start and s.submittedAt < :end "
            + "group by s.problem.difficulty")
    List<DifficultyCount> aggregateDifficultyCountsByUserAndPeriod(
            @Param("userId") Long userId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /**
     * 오답 유형(verdict) 집계 — AC는 정답이라 "틀린 유형"이 아니고, PENDING은 아직 채점이
     * 끝나지 않은 상태라 오답으로 볼 수 없으므로 둘 다 제외한다.
     */
    @Query("select s.verdict as verdict, count(s) as count "
            + "from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :start and s.submittedAt < :end "
            + "and s.verdict not in ("
            + "com.cocky.cockyserver.domain.submission.entity.Verdict.AC, "
            + "com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING) "
            + "group by s.verdict")
    List<VerdictCount> aggregateWrongVerdictCountsByUserAndPeriod(
            @Param("userId") Long userId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    interface LanguageCount {
        Language getLanguage();
        Long getCount();
    }

    interface DifficultyCount {
        Difficulty getDifficulty();
        Long getCount();
    }

    interface VerdictCount {
        Verdict getVerdict();
        Long getCount();
    }
}
