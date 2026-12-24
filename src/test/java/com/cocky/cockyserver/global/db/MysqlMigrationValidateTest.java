package com.cocky.cockyserver.global.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.cocky.cockyserver.domain.post.repository.PostRepository;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import com.cocky.cockyserver.domain.ranking.entity.ScopeType;
import com.cocky.cockyserver.domain.ranking.repository.RankingSnapshotRepository;
import com.cocky.cockyserver.global.entity.PeriodType;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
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

    @Autowired
    ProblemRepository problemRepository;

    @Autowired
    PostRepository postRepository;

    @Autowired
    RankingSnapshotRepository rankingSnapshotRepository;

    // 검색어 없음 / LIKE 와일드카드("%", "_")가 들어간 검색어. H2가 아니라 실제 MySQL에서 JPQL이 SQL로
    // 번역되어 실행되는지(replace/escape 구문 포함)를 확인한다.
    private static final String[] KEYWORDS = {null, "%", "_"};

    @Test
    void 문제_목록_검색_쿼리_3개가_검색어_없음과_와일드카드에서_MySQL로_실행된다() {
        LocalDateTime now = LocalDateTime.now();
        for (String keyword : KEYWORDS) {
            assertThatCode(() -> {
                problemRepository.searchOpenOrderByLatest(now, null, null, keyword, PageRequest.of(0, 20));
                problemRepository.searchOpenAll(now, null, null, keyword);
                problemRepository.searchOpenOrderByDifficulty(now, null, null, keyword, PageRequest.of(0, 20));
            }).as("keyword=%s", keyword).doesNotThrowAnyException();
        }
    }

    @Test
    void 게시판_검색이_검색어_없음과_와일드카드에서_MySQL로_실행된다() {
        for (String keyword : KEYWORDS) {
            assertThatCode(() -> postRepository.search(null, keyword, PageRequest.of(0, 20)))
                    .as("keyword=%s", keyword).doesNotThrowAnyException();
        }
    }

    @Test
    void 랭킹의_최신_회차와_직전_회차_조회가_MySQL로_실행된다() {
        assertThatCode(() -> {
            rankingSnapshotRepository.findLatestRoundId(PeriodType.TWO_DAY, ScopeType.SCHOOL);
            rankingSnapshotRepository.findPreviousRoundId(PeriodType.TWO_DAY, ScopeType.SCHOOL, 1L);
        }).doesNotThrowAnyException();
    }
}
