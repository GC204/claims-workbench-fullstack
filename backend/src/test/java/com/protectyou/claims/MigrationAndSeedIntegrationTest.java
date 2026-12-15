package com.protectyou.claims;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestMethodOrder(MethodOrderer.Random.class)
class MigrationAndSeedIntegrationTest extends AbstractPostgresIntegrationTest {
    @BeforeEach
    void reloadSeed() {
        resetAndReloadSeed();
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
