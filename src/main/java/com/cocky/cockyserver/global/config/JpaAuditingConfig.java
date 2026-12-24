package com.cocky.cockyserver.global.config;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * JPA Auditing(@CreatedDate/@LastModifiedDate)의 시각을 {@link Clock}(KST)으로 통일한다.
 * 엔티티가 생성자에서 {@code LocalDateTime.now()}를 직접 찍으면 JVM 기본 시간대에 좌우되고
 * 테스트에서 시각을 고정할 수 없다.
 */
@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
public class JpaAuditingConfig {

    @Bean
    public DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(LocalDateTime.now(clock));
    }
}
