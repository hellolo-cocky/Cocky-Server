package com.cocky.cockyserver.domain.submission.repository;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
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
            + "p.titleJa as problemTitleJa, "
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

    @Modifying
    @Query("update Submission s set s.feedbackCommentJa = :comment where s.id = :id")
    int updateFeedbackCommentJa(@Param("id") Long id, @Param("comment") String comment);

    /** 같은 코드 재제출 시 AI 피드백을 재사용하려고 이전 제출(피드백이 있는 것만)을 최신순으로 조회한다. */
    List<Submission> findTop20ByUserIdAndProblemIdAndFeedbackCommentIsNotNullOrderByIdDesc(Long userId, Long problemId);

    interface SubmissionHistoryRow {
        Long getSubmissionId();
        Long getProblemId();
        String getProblemTitle();
        String getProblemTitleJa();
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
     * 난이도별 내 최고 점수와 해결 문제 수를 group by 한 번으로 집계한다. PENDING(채점 미완료)은 제외하므로
     * 채점 완료 제출이 없는 난이도는 행 자체가 없다 — 빈 난이도 채우기는 서비스 책임.
     * bestScore는 재제출 여부와 무관하게 전체 제출의 max, solvedCount는 랭킹과 같은 기준(is_latest AND AC)이다.
     */
    @Query("select p.difficulty as difficulty, max(s.score) as bestScore, "
            + "count(distinct case when s.latest = true "
            + "and s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC "
            + "then p.id end) as solvedCount "
            + "from Submission s join s.problem p where s.user.id = :userId "
            + "and s.verdict <> com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING "
            + "group by p.difficulty")
    List<DifficultyBestScore> aggregateBestScoresByUserId(@Param("userId") Long userId);

    interface DifficultyBestScore {
        Difficulty getDifficulty();
        BigDecimal getBestScore();
        Long getSolvedCount();
    }

    /**
     * 오답 노트. 오답(WA/TLE/RE/CE) 이력이 있는 문제당 1행이며, 그 행은 "가장 최근 오답 제출"이다
     * (같은 user·problem에 id가 더 큰 오답이 없는 행).
     * MySQL 8.0 EXPLAIN 기준으로 not exists 서브쿼리는 V16 (problem_id, user_id, verdict) + PK(id)로 커버링되고,
     * 바깥 조회는 V14 (user_id, submitted_at)를 탄다(목록은 역순 스캔이라 별도 정렬이 없다).
     * solved는 마지막 제출(is_latest)이 AC인지다. join이 아니라 exists라서 is_latest가 중복돼도 행이 늘지 않는다.
     * solved 파라미터가 null이면 전체. 정렬은 쿼리에 고정하고 호출부는 정렬 없는 Pageable만 넘긴다.
     */
    @Query(value = "select p.id as problemId, p.title as problemTitle, p.titleJa as problemTitleJa, "
            + "p.difficulty as difficulty, "
            + "s.verdict as lastVerdict, s.id as lastSubmissionId, s.submittedAt as lastSubmittedAt, "
            + "case when exists (" + LATEST_IS_AC + ") then true else false end as solved "
            + "from Submission s join s.problem p where " + LAST_WRONG_CONDITION
            + "order by s.submittedAt desc, s.id desc",
            countQuery = "select count(s) from Submission s where " + LAST_WRONG_CONDITION)
    Page<WrongNoteRow> findWrongNotesByUserId(@Param("userId") Long userId,
                                              @Param("solved") Boolean solved,
                                              Pageable pageable);

    /** 바깥 쿼리의 s와 같은 문제에서 마지막 제출이 AC인지 보는 서브쿼리. */
    String LATEST_IS_AC = "select 1 from Submission l where l.user.id = :userId and l.problem = s.problem "
            + "and l.latest = true and l.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC";

    String WRONG_VERDICTS = "(com.cocky.cockyserver.domain.submission.entity.Verdict.WA, "
            + "com.cocky.cockyserver.domain.submission.entity.Verdict.TLE, "
            + "com.cocky.cockyserver.domain.submission.entity.Verdict.RE, "
            + "com.cocky.cockyserver.domain.submission.entity.Verdict.CE)";

    /** 목록과 countQuery가 같은 조건을 쓰도록 묶어 둔 where 절. */
    String LAST_WRONG_CONDITION = "s.user.id = :userId and s.verdict in " + WRONG_VERDICTS + " "
            + "and not exists (select 1 from Submission newer where newer.user.id = :userId "
            + "and newer.problem = s.problem and newer.id > s.id and newer.verdict in " + WRONG_VERDICTS + ") "
            + "and (:solved is null "
            + "or (:solved = true and exists (" + LATEST_IS_AC + ")) "
            + "or (:solved = false and not exists (" + LATEST_IS_AC + "))) ";

    interface WrongNoteRow {
        Long getProblemId();
        String getProblemTitle();
        String getProblemTitleJa();
        Difficulty getDifficulty();
        Verdict getLastVerdict();
        Long getLastSubmissionId();
        LocalDateTime getLastSubmittedAt();
        Boolean getSolved();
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
     * 내림차순 정렬 시 유저 id 오름차순으로 tie-break한다. 채점 미완료(PENDING) 제출은 점수 집계에서 제외한다
     * (스냅샷 배치와 진행 중 기간 실시간 랭킹이 같은 쿼리를 쓴다).
     */
    @Query("select s.user.id as userId, sum(s.score) as totalScore "
            + "from Submission s where s.latest = true and s.problem.round.id = :roundId "
            + "and s.verdict <> com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING "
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
            + "and s.verdict <> com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING "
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
     * {@link #aggregateStatsByProblemId}와 같은 기준(PENDING 제외, 유저 기준 정답률)을 여러 문제에 대해
     * 한 번에 집계한다(N+1 방지). 제출이 0건인 문제는 행이 없다 — 호출 측이 0으로 취급한다.
     */
    @Query("select s.problem.id as problemId, count(s) as submissionCount, "
            + "count(distinct case when s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC "
            + "then s.user.id end) as acceptedUserCount, "
            + "count(distinct s.user.id) as attemptedUserCount "
            + "from Submission s where s.problem.id in :problemIds "
            + "and s.verdict <> com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING "
            + "group by s.problem.id")
    List<ProblemSubmissionStatsRow> aggregateStatsByProblemIds(@Param("problemIds") Collection<Long> problemIds);

    interface ProblemSubmissionStatsRow extends ProblemSubmissionStats {
        Long getProblemId();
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
     * 기간 피드백({@code PeriodStats}) 집계 쿼리. 언어별·난이도별은 "푼 문제 수"(AC를 받은 서로 다른 문제,
     * count distinct problem)이고, 오답 유형만 제출 기준이다(AC·PENDING 제외). 제출 수·푼 문제 수 합계는
     * {@link #countSubmissionsByUserAndPeriod}·{@link #countSolvedProblemsByUserAndPeriod}가 따로 구한다 —
     * 세 쿼리를 하나로 합치지 않고 목적별로 분리했다(데모 규모라 가독성이 우선, 인터페이스 projection으로 매핑).
     */
    @Query("select s.language as language, count(distinct s.problem.id) as count "
            + "from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :start and s.submittedAt < :end "
            + "and s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC "
            + "group by s.language")
    List<LanguageCount> aggregateLanguageCountsByUserAndPeriod(
            @Param("userId") Long userId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("select s.problem.difficulty as difficulty, count(distinct s.problem.id) as count "
            + "from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :start and s.submittedAt < :end "
            + "and s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC "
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

    /** 기간 내 제출 수(정답·오답 모두, PENDING 제외). 같은 문제를 여러 번 제출하면 그만큼 센다. */
    @Query("select count(s) from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :start and s.submittedAt < :end "
            + "and s.verdict <> com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING")
    long countSubmissionsByUserAndPeriod(
            @Param("userId") Long userId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /** 기간 내 푼 문제 수(AC를 받은 서로 다른 문제). 언어가 달라도 같은 문제는 1개. */
    @Query("select count(distinct s.problem.id) from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :start and s.submittedAt < :end "
            + "and s.verdict = com.cocky.cockyserver.domain.submission.entity.Verdict.AC")
    long countSolvedProblemsByUserAndPeriod(
            @Param("userId") Long userId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /** 날짜별 제출 수(PENDING 제외) — 연속 풀이·요일별 제출 수 계산용. from 이후만 센다. */
    @Query("select cast(s.submittedAt as LocalDate) as day, count(s) as count from Submission s "
            + "where s.user.id = :userId and s.submittedAt >= :from "
            + "and s.verdict <> com.cocky.cockyserver.domain.submission.entity.Verdict.PENDING "
            + "group by cast(s.submittedAt as LocalDate)")
    List<DailyCount> aggregateDailySubmissionCounts(@Param("userId") Long userId, @Param("from") LocalDateTime from);

    interface DailyCount {
        java.time.LocalDate getDay();

        Long getCount();
    }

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
