package com.cocky.cockyserver.domain.round.entity;

import com.cocky.cockyserver.domain.topic.entity.Topic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Round {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "topic_id", nullable = false)
    private Topic topic;

    @Column(name = "round_date", nullable = false)
    private LocalDate roundDate;


    @Column(name = "open_at", nullable = false)
    private LocalDateTime openAt;

    @Column(name = "close_at", nullable = false)
    private LocalDateTime closeAt;

    /**
     * DB 컬럼 {@code is_active}. 이름과 달리 "지금 진행 중인 회차"가 아니라 "문제 생성이 끝나 공개된 회차"라는
     * 뜻이다. 문제 생성에 성공하면 {@link #activate()}로 true가 되고, 회차가 끝나도 false로 돌아가지 않는다.
     * 진행 중인지는 {@code openAt}/{@code closeAt}으로 판단한다.
     */
    @Column(name = "is_active", nullable = false)
    private boolean active;

    public Round(Topic topic, LocalDate roundDate, LocalDateTime openAt, LocalDateTime closeAt) {
        this.topic = topic;
        this.roundDate = roundDate;
        this.openAt = openAt;
        this.closeAt = closeAt;
        this.active = false;
    }

    public void activate() {
        this.active = true;
    }
}
