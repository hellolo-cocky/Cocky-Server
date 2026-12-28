package com.cocky.cockyserver.domain.problem.entity;

import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.global.i18n.ContentLang;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import lombok.NoArgsConstructor;

@Entity
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Problem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "round_id", nullable = false)
    private Round round;

    @Column(nullable = false, length = 200)
    private String title;

    @Lob
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /** 일본어 번역. 번역 전이면 null이고 한국어 원문을 쓴다. */
    @Column(name = "title_ja", length = 200)
    private String titleJa;

    @Lob
    @Column(name = "content_ja", columnDefinition = "TEXT")
    private String contentJa;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Language language;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Difficulty difficulty;

    @Column(name = "is_ai_generated", nullable = false)
    private boolean aiGenerated;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Problem(Round round, String title, String content, Language language, Difficulty difficulty,
                   boolean aiGenerated) {
        this.round = round;
        this.title = title;
        this.content = content;
        this.language = language;
        this.difficulty = difficulty;
        this.aiGenerated = aiGenerated;
    }

    public void applyJapanese(String titleJa, String contentJa) {
        this.titleJa = titleJa;
        this.contentJa = contentJa;
    }

    public String getTitle(ContentLang lang) {
        return lang.pick(title, titleJa);
    }

    public String getContent(ContentLang lang) {
        return lang.pick(content, contentJa);
    }
}
