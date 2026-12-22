package com.cocky.cockyserver.global.db;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 실제 MySQL 8.0에 Flyway 마이그레이션 전체를 적용하고 {@code ddl-auto: validate}로 엔티티와 스키마가
 * 맞는지 확인한다. 다른 테스트는 H2 + create-drop이라 마이그레이션 SQL 오류나 엔티티 불일치를 못 잡는다.
 *
 * <p>컨텍스트가 뜨는 것 자체가 검증이다(마이그레이션이 깨지거나 validate가 실패하면 기동 실패).
 * Docker가 없는 환경에서는 건너뛴다(CI는 Docker가 있어 실행된다).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class MysqlMigrationValidateTest {

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.0");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 모든_마이그레이션이_MySQL에_적용되고_엔티티와_스키마가_일치한다() {
        Integer applied = jdbcTemplate.queryForObject(
                "select count(*) from flyway_schema_history where success = 1", Integer.class);
        Integer failed = jdbcTemplate.queryForObject(
                "select count(*) from flyway_schema_history where success = 0", Integer.class);

        assertThat(applied).isGreaterThan(0);
        assertThat(failed).isZero();
    }
}
