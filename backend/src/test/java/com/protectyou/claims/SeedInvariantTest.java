package com.protectyou.claims;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers
class SeedInvariantTest {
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

    private static final List<String> INVARIANT_QUERIES = List.of(
        """
        SELECT count(*)
        FROM claim c
        WHERE c.reserve_amount
            < COALESCE((
                SELECT sum(p.amount)
                FROM payment p
                WHERE p.claim_id = c.id
                  AND p.status = 'PAID'
            ), 0)
            + COALESCE((
                SELECT sum(p.amount)
                FROM payment p
                WHERE p.claim_id = c.id
                  AND p.status = 'PENDING'
            ), 0)
        """,
        """
        SELECT count(*)
        FROM claim c
        WHERE c.status IN ('CLOSED', 'REJECTED')
          AND EXISTS (
              SELECT 1
              FROM payment p
              WHERE p.claim_id = c.id
                AND p.status = 'PENDING'
          )
        """,
        """
        SELECT count(*)
        FROM claim c
        WHERE c.status IN ('CLOSED', 'REJECTED')
          AND c.reserve_amount <> COALESCE((
              SELECT sum(p.amount)
              FROM payment p
              WHERE p.claim_id = c.id
                AND p.status = 'PAID'
          ), 0)
        """,
        """
        SELECT count(*)
        FROM claim c
        JOIN policy p ON p.id = c.policy_id
        WHERE c.currency <> p.currency
        """,
        """
        SELECT count(*)
        FROM claim c
        JOIN policy p ON p.id = c.policy_id
        WHERE c.loss_date < p.effective_from
           OR c.loss_date > p.effective_to
        """,
        """
        SELECT count(*)
        FROM claim c
        WHERE c.status = 'REOPENED'
          AND GREATEST(
              c.reserve_amount - COALESCE((
                  SELECT sum(p.amount)
                  FROM payment p
                  WHERE p.claim_id = c.id
                    AND p.status = 'PAID'
              ), 0),
              0
          ) <> 0
        """
    );

    @Test
    void everySeedInvariantHasZeroViolations() {
        for (String query : INVARIANT_QUERIES) {
            Integer violations = jdbcTemplate.queryForObject(query, Integer.class);
            assertThat(violations).as(query).isZero();
        }

        Integer staleAwaiting = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM claim WHERE status = 'AWAITING_REPAIRER'",
            Integer.class
        );
        assertThat(staleAwaiting).isGreaterThan(0);

        Integer breachClaims = jdbcTemplate.queryForObject(
            """
            SELECT count(*)
            FROM claim c
            JOIN policy p ON p.id = c.policy_id
            WHERE c.reserve_amount > p.coverage_limit
            """,
            Integer.class
        );
        assertThat(breachClaims).isGreaterThan(0);
    }

    @Test
    void claimEventRejectsUpdates() {
        assertThatThrownBy(() ->
            jdbcTemplate.update(
                "UPDATE claim_event SET event_type = 'CHANGED' WHERE id = (SELECT id FROM claim_event LIMIT 1)"
            )
        ).isInstanceOf(DataAccessException.class);
    }
}
