package com.protectyou.claims;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@TestMethodOrder(MethodOrderer.Random.class)
class SeedInvariantTest extends AbstractPostgresIntegrationTest {
    @BeforeEach
    void reloadSeed() {
        resetAndReloadSeed();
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

        Integer staleAwaitingWithoutRecentEntry = jdbcTemplate.queryForObject(
            """
            SELECT count(*)
            FROM claim c
            WHERE c.status = 'AWAITING_REPAIRER'
              AND NOT EXISTS (
                  SELECT 1
                  FROM claim_event e
                  WHERE e.claim_id = c.id
                    AND e.payload->>'from' = 'UNDER_REVIEW'
                    AND e.payload->>'to' = 'AWAITING_REPAIRER'
                    AND floor(extract(epoch FROM (CURRENT_TIMESTAMP - e.occurred_at)) / 86400)
                        BETWEEN 4 AND 10
              )
            """,
            Integer.class
        );
        assertThat(staleAwaitingWithoutRecentEntry).isZero();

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
