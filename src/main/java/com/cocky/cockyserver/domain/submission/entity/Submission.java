package com.cocky.cockyserver.domain.submission.entity;

import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Submission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "problem_id", nullable = false)
    private Problem problem;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Language language;

    @Lob
    @Column(nullable = false, columnDefinition = "TEXT")
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Verdict verdict;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal score;

    @Column(name = "time_score", precision = 5, scale = 2)
    private BigDecimal timeScore;

    @Column(name = "readability_score", precision = 5, scale = 2)
    private BigDecimal readabilityScore;

    @Column(name = "originality_score", precision = 5, scale = 2)
    private BigDecimal originalityScore;

    @Lob
    @Column(name = "feedback_comment", columnDefinition = "TEXT")
    private String feedbackComment;

    /** feedbackComment의 일본어 번역. 일본어로 처음 볼 때 채운다. */
    @Lob
    @Column(name = "feedback_comment_ja", columnDefinition = "TEXT")
    private String feedbackCommentJa;

    @Column(name = "is_latest", nullable = false)
    private boolean latest;

    /**
     * 제출 단위 익명 덮어쓰기. 요청에 isAnonymous가 없으면 서비스 계층이 제출 시점
     * user.isAnonymousDefault() 값을 그대로 넘겨서 저장한다 — 여기서는 결정된 최종 값만 받는다.
     */
    @Column(name = "is_anonymous", nullable = false)
    private boolean anonymous;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private LocalDateTime submittedAt;

    /** 컴파일 에러일 때만 채운다(최대 4,000자). 예전 제출은 null. */
    @Column(name = "compile_output", length = 4000)
    private String compileOutput;

    @Column(name = "passed_count")
    private Integer passedCount;

    @Column(name = "total_count")
    private Integer totalCount;

    public Submission(User user, Problem problem, Language language, String code, boolean anonymous) {
        this(user, problem, language, code, anonymous, LocalDateTime.now());
    }

    /** submittedAt은 제출을 받은 시각이다(채점·AI 호출이 자정을 넘겨도 그날 제출로 기록하기 위해 호출 측이 넘긴다). */
    public Submission(User user, Problem problem, Language language, String code, boolean anonymous,
                      LocalDateTime submittedAt) {
        this.user = user;
        this.problem = problem;
        this.language = language;
        this.code = code;
        this.verdict = Verdict.PENDING;
        this.score = BigDecimal.ZERO.setScale(2);
        this.latest = true;
        this.anonymous = anonymous;
        this.submittedAt = submittedAt;
    }

    /** 채점 상세 저장. compileOutput은 CE일 때만 의미가 있고 4,000자로 자른다. */
    public void recordJudgeDetail(String compileOutput, int passedCount, int totalCount) {
        this.compileOutput = compileOutput == null || compileOutput.isEmpty() ? null
                : compileOutput.length() > MAX_COMPILE_OUTPUT_LENGTH
                        ? compileOutput.substring(0, MAX_COMPILE_OUTPUT_LENGTH) : compileOutput;
        this.passedCount = passedCount;
        this.totalCount = totalCount;
    }

    private static final int MAX_COMPILE_OUTPUT_LENGTH = 4000;

    public void updateResult(Verdict verdict, BigDecimal score) {
        this.verdict = verdict;
        this.score = score;
    }

    public void applyFeedback(BigDecimal timeScore, BigDecimal readabilityScore,
                               BigDecimal originalityScore, String comment) {
        this.timeScore = timeScore;
        this.readabilityScore = readabilityScore;
        this.originalityScore = originalityScore;
        this.feedbackComment = comment;
    }

    /** AI 피드백 가산점 합(time+readability+originality). 하나라도 없으면 아직 피드백이 없는 것이라 null. */
    public BigDecimal aiScore() {
        return sumAiScores(timeScore, readabilityScore, originalityScore);
    }

    public static BigDecimal sumAiScores(BigDecimal time, BigDecimal readability, BigDecimal originality) {
        if (time == null || readability == null || originality == null) {
            return null;
        }
        return time.add(readability).add(originality);
    }
}
