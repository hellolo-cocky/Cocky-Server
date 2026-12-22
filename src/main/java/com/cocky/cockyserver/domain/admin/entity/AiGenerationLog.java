package com.cocky.cockyserver.domain.admin.entity;

import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.round.entity.Round;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import lombok.NoArgsConstructor;

@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(name = "ai_generation_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiGenerationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "round_id", nullable = false)
    private Round round;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "problem_id")
    private Problem problem;

    @Column(name = "sequence_no", nullable = false, columnDefinition = "TINYINT")
    private Integer sequenceNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private GenerationStatus status;

    @Column(length = 100)
    private String subtype;

    /** 이 시도의 언어(PYTHON/C/JAVA). V21 이전 기록은 null. */
    @Column(length = 10)
    private String language;

    /** 이 시도의 난이도(EASY/NORMAL/HARD). V21 이전 기록은 null. */
    @Column(length = 10)
    private String difficulty;

    @Lob
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "retry_count", nullable = false, columnDefinition = "TINYINT")
    private Integer retryCount;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private AiGenerationLog(Round round, Problem problem, Integer sequenceNo, GenerationStatus status,
                             String subtype, String errorMessage, Integer retryCount,
                             String language, String difficulty) {
        this.round = round;
        this.problem = problem;
        this.sequenceNo = sequenceNo;
        this.status = status;
        this.subtype = subtype;
        this.errorMessage = errorMessage;
        this.retryCount = retryCount;
        this.language = language;
        this.difficulty = difficulty;
    }

    public static AiGenerationLog success(Round round, Problem problem, Integer sequenceNo, String subtype,
                                           Integer retryCount) {
        String language = problem == null ? null : problem.getLanguage().name();
        String difficulty = problem == null ? null : problem.getDifficulty().name();
        return new AiGenerationLog(round, problem, sequenceNo, GenerationStatus.SUCCESS, subtype, null, retryCount,
                language, difficulty);
    }

    public static AiGenerationLog failure(Round round, Integer sequenceNo, String errorMessage, Integer retryCount) {
        return failure(round, sequenceNo, errorMessage, retryCount, null, null);
    }

    public static AiGenerationLog failure(Round round, Integer sequenceNo, String errorMessage, Integer retryCount,
                                           String language, String difficulty) {
        return new AiGenerationLog(round, null, sequenceNo, GenerationStatus.FAILED, null, errorMessage, retryCount,
                language, difficulty);
    }
}
