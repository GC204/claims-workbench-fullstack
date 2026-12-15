package com.protectyou.claims;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public abstract class AbstractPostgresIntegrationTest {
    protected static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16")
        .withDatabaseName("claims")
        .withUsername("claims")
        .withPassword("claims");

    static {
        postgres.start();
    }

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
    protected JdbcTemplate jdbcTemplate;

    protected void resetAndReloadSeed() {
        jdbcTemplate.execute(
            "TRUNCATE TABLE idempotency_record, payment, claim_event, document, repairer_message, "
                + "outbox_message, claim, claimant, policy, adjuster RESTART IDENTITY CASCADE"
        );
        for (String seedScript : new String[]{
            "db/migration/V2__seed.sql",
            "db/migration/V3__awaiting_repairer_entry_events.sql"
        }) {
            try (Scanner scanner = new Scanner(
                new ClassPathResource(seedScript).getInputStream(),
                StandardCharsets.UTF_8
            ).useDelimiter(";")) {
                while (scanner.hasNext()) {
                    String statement = scanner.next().trim();
                    if (!statement.isEmpty()) {
                        jdbcTemplate.execute(statement);
                    }
                }
            } catch (Exception exception) {
                throw new IllegalStateException("Unable to reload seed SQL: " + seedScript, exception);
            }
        }
    }
}
