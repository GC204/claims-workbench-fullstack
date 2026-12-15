package com.protectyou.claims;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class MigrationAndSeedIntegrationTest {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16")
        .withDatabaseName("claims")
        .withUsername("claims")
        .withPassword("claims");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.datasource.hikari.data-source-properties.timeZone", () -> "UTC");
        registry.add("spring.jpa.properties.hibernate.jdbc.time_zone", () -> "UTC");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void bootsWithMigrationsAndSeedData() {
        assertThat(jdbcTemplate.queryForObject("select count(*) from adjuster", Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("select count(*) from claimant", Integer.class)).isEqualTo(40);
        assertThat(jdbcTemplate.queryForObject("select count(*) from policy", Integer.class)).isEqualTo(40);
        assertThat(jdbcTemplate.queryForObject("select count(*) from claim", Integer.class)).isEqualTo(40);
        assertThat(jdbcTemplate.queryForObject("select count(*) from payment", Integer.class)).isEqualTo(64);
        assertThat(jdbcTemplate.queryForObject("select count(*) from claim_event", Integer.class)).isEqualTo(40);
        assertThat(jdbcTemplate.queryForObject("select count(*) from document", Integer.class)).isEqualTo(12);
        assertThat(jdbcTemplate.queryForObject("select count(*) from repairer_message", Integer.class)).isEqualTo(12);
        assertThat(jdbcTemplate.queryForObject("select count(*) from outbox_message", Integer.class)).isEqualTo(12);
        assertThat(jdbcTemplate.queryForObject("select count(*) from idempotency_record", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from flyway_schema_history where success",
            Integer.class
        )).isGreaterThanOrEqualTo(2);
    }
}
