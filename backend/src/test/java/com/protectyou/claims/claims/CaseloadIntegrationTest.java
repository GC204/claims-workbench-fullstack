package com.protectyou.claims.claims;

import com.protectyou.claims.AbstractPostgresIntegrationTest;
import com.protectyou.claims.shared.enums.ClaimStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import com.protectyou.claims.claims.Claim;
import com.protectyou.claims.claims.PaymentRepository;
import com.protectyou.claims.exposure.ExposureCalculator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestMethodOrder(MethodOrderer.Random.class)
@AutoConfigureMockMvc
@Import(CaseloadSqlCountingTestConfiguration.class)
class CaseloadIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CaseloadRepository caseloadRepository;
    @Autowired
    private CaseloadProperties caseloadProperties;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private ExposureCalculator exposureCalculator;
    @Autowired
    private ClaimRepository claimRepository;
    @Autowired
    private CaseloadSqlCountingTestConfiguration.CaseloadSqlStatementCounter sqlStatementCounter;

    private static final UUID ADJUSTER_1 =
        UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ADJUSTER_2 =
        UUID.fromString("00000000-0000-4000-8000-000000000002");

    @BeforeEach
    void resetClaims() {
        clearFixtures();
    }

    @Test
    void onlyOwnClaimsAndEachFilter() throws Exception {
        Fixture own = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1000", "300", "200");
        createFixture(ADJUSTER_2, "EU", "PROPERTY", "EUR",
            ClaimStatus.APPROVED, "900", "100", "0");

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(header().string("Vary", "X-Adjuster-Id"));

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("status", "UNDER_REVIEW")
                .param("market", "US")
                .param("type", "MOTOR")
                .param("currency", "USD")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(1));
    }

    @Test
    void sortOrdersAndStableTieBreak() throws Exception {
        Fixture one = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1000", "300", "100");
        Fixture two = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1200", "200", "200");

        for (String sort : new String[]{
            "reported_date_desc",
            "reported_date_asc",
            "exposure_desc",
            "awaiting_repairer_age_desc"
        }) {
            MvcResult result = mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                    .param("sort", sort)
                    .param("currency", "USD")
                    .header("X-Adjuster-Id", ADJUSTER_1))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                    .jsonPath("$.items.length()").value(2))
                .andReturn();
            String json = result.getResponse().getContentAsString();
            if ("reported_date_desc".equals(sort) || "reported_date_asc".equals(sort)) {
                UUID lower = one.claimId.toString().compareTo(two.claimId.toString()) <= 0
                    ? one.claimId
                    : two.claimId;
                UUID higher = lower.equals(one.claimId)
                    ? two.claimId
                    : one.claimId;
                assertThat(json.indexOf(lower.toString()))
                    .isLessThan(json.indexOf(higher.toString()));
            }
        }
    }

    @Test
    void paginationAndPerCurrencyTotalsUseWholeFilteredSet() throws Exception {
        createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1000", "300", "100");
        createFixture(ADJUSTER_1, "US", "PROPERTY", "USD",
            ClaimStatus.APPROVED, "1200", "400", "200");
        createFixture(ADJUSTER_1, "EU", "MOTOR", "EUR",
            ClaimStatus.UNDER_REVIEW, "900", "100", "50");

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("size", "1")
                .param("page", "1")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(3))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.per_currency_totals.length()").value(2));
    }

    @Test
    void flagThresholdsAtBoundaries() throws Exception {
        Fixture reported = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1000", "300", "100");
        jdbcTemplate.update(
            "update claim set reported_date=? where id=?",
            OffsetDateTime.now().minusDays(caseloadProperties.reportedAgedDays()),
            reported.claimId
        );
        jdbcTemplate.update(
            "insert into claim_event(id,claim_id,event_type,payload,occurred_at,actor_adjuster_id) "
                + "values (?, ?, 'CLAIM_STATUS_CHANGED', ?::jsonb, ?, ?)",
            UUID.randomUUID(),
            reported.claimId,
            "{\"from\":\"UNDER_REVIEW\",\"to\":\"AWAITING_REPAIRER\"}",
            OffsetDateTime.now().minusDays(caseloadProperties.awaitingRepairerAgedDays()),
            ADJUSTER_1
        );
        jdbcTemplate.update(
            "update claim set status='AWAITING_REPAIRER' where id=?",
            reported.claimId
        );

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("flag", "REPORTED_AGED")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(1));

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("flag", "AWAITING_REPAIRER_AGED")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(1));
    }

    @Test
    void exposureBreachFlag() throws Exception {
        createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1501", "300", "100");

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("flag", "EXPOSURE_BREACH")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(1));
    }

    @Test
    void etag304AndChangesAfterStatusAndPayment() throws Exception {
        Fixture fixture = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1000", "300", "200");
        jdbcTemplate.update(
            "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) "
                + "values (?, ?, 50, 'CANCELLED', 'USD', '2026-11-10 10:00:00+00', NULL)",
            UUID.randomUUID(),
            fixture.claimId
        );

        MvcResult first = mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andReturn();
        String etag = first.getResponse().getHeader("ETag");

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-None-Match", etag))
            .andExpect(status().isNotModified())
            .andExpect(header().string("Vary", "X-Adjuster-Id"));

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-None-Match", "W/" + etag))
            .andExpect(status().isNotModified());

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-None-Match", "\"different\", " + etag))
            .andExpect(status().isNotModified());

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-None-Match", "*"))
            .andExpect(status().isNotModified());

        jdbcTemplate.update(
            "update claim set status='APPROVED', version=version+1 where id=?",
            fixture.claimId
        );
        MvcResult afterStatus = mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andReturn();
        assertThat(afterStatus.getResponse().getHeader("ETag")).isNotEqualTo(etag);

        jdbcTemplate.update(
            "update payment set status='PAID', paid_at=? where claim_id=?",
            OffsetDateTime.now(),
            fixture.claimId
        );
        MvcResult afterPayment = mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andReturn();
        assertThat(afterPayment.getResponse().getHeader("ETag"))
            .isNotEqualTo(afterStatus.getResponse().getHeader("ETag"));
    }

    @Test
    void reportedAgeAndEtagChangeWhenReportedDateCrossesThreshold() throws Exception {
        Fixture fixture = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1000", "300", "200");
        OffsetDateTime beforeThreshold = OffsetDateTime.now().minusDays(6);
        jdbcTemplate.update(
            "update claim set reported_date=? where id=?",
            beforeThreshold,
            fixture.claimId
        );

        MvcResult before = mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.items[0].sla.days_since_reported").value(org.hamcrest.Matchers.lessThan(7)))
            .andReturn();
        String beforeEtag = before.getResponse().getHeader("ETag");
        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("flag", "REPORTED_AGED")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(0));

        jdbcTemplate.update(
            "update claim set reported_date=? where id=?",
            OffsetDateTime.now().minusDays(7),
            fixture.claimId
        );

        MvcResult after = mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.items[0].sla.days_since_reported").value(org.hamcrest.Matchers.greaterThanOrEqualTo(7)))
            .andReturn();
        assertThat(after.getResponse().getHeader("ETag")).isNotEqualTo(beforeEtag);

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("flag", "REPORTED_AGED")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(1));
        assertThat(jdbcTemplate.queryForObject(
            "select version from claim where id=?",
            Long.class,
            fixture.claimId
        )).isEqualTo(1L);
    }

    @Test
    void awaitingRepairerAgeFallsBackToReportedDateWithoutEntryEvent() throws Exception {
        Fixture fixture = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.AWAITING_REPAIRER, "1000", "300", "200");
        jdbcTemplate.update(
            "update claim set reported_date=? where id=?",
            OffsetDateTime.now().minusDays(5),
            fixture.claimId
        );

        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("flag", "AWAITING_REPAIRER_AGED")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.page.total_elements").value(1))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.items[0].sla.awaiting_repairer_age").value(
                    org.hamcrest.Matchers.greaterThanOrEqualTo(3)
                ));
    }

    @Test
    void invalidParamsAndMissingAdjuster() throws Exception {
        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .param("sort", "bad")
                .param("flag", "bad")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.errors").isArray());

        mockMvc.perform(get("/api/v1/adjusters/me/caseload"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void sqlExposureMatchesExposureCalculator() {
        Fixture fixture = createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
            ClaimStatus.UNDER_REVIEW, "1000", "300", "200");
        jdbcTemplate.update(
            "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) "
                + "values (?, ?, 50, 'CANCELLED', 'USD', '2026-11-10 10:00:00+00', NULL)",
            UUID.randomUUID(),
            fixture.claimId
        );

        CaseloadQuery query = new CaseloadQuery(
            null,
            null,
            null,
            "USD",
            null,
            "reported_date_desc",
            0,
            20
        );
        caseloadRepository.fingerprint(ADJUSTER_1, query, caseloadProperties);
        CaseloadDtos.CaseloadPage page = caseloadRepository.query(
            ADJUSTER_1,
            query,
            caseloadProperties
        );
        assertThat(page.items()).hasSize(1);
        CaseloadDtos.CaseloadItem item = page.items().get(0);
        assertThat(item.exposure().paid()).isEqualTo("300");
        assertThat(item.exposure().committed()).isEqualTo("200");
        assertThat(item.exposure().outstandingReserve()).isEqualTo("700");
        assertThat(item.exposure().policyHeadroom()).isEqualTo("500");

        var payments = paymentRepository.findByClaimId(fixture.claimId);
        Claim claim = claimRepository.findById(fixture.claimId).orElseThrow();
        BigDecimal coverageLimit = jdbcTemplate.queryForObject(
            "select p.coverage_limit from policy p join claim c on c.policy_id=p.id where c.id=?",
            BigDecimal.class,
            fixture.claimId
        );
        var calculatorExposure = exposureCalculator.calculate(
            claim.getCurrency(),
            claim.getReserveAmount(),
            coverageLimit,
            payments
        );
        assertThat(item.exposure().paid())
            .isEqualTo(calculatorExposure.paid().stripTrailingZeros().toPlainString());
        assertThat(item.exposure().committed())
            .isEqualTo(calculatorExposure.committed().stripTrailingZeros().toPlainString());
        assertThat(item.exposure().outstandingReserve())
            .isEqualTo(calculatorExposure.outstandingReserve().stripTrailingZeros().toPlainString());
        assertThat(item.exposure().coverageLimit())
            .isEqualTo(calculatorExposure.coverageLimit().stripTrailingZeros().toPlainString());
        assertThat(item.exposure().policyHeadroom())
            .isEqualTo(calculatorExposure.policyHeadroom().stripTrailingZeros().toPlainString());
        assertThat(item.exposure().breach()).isEqualTo(calculatorExposure.breach());
    }

    @Test
    void sqlStatementCountIsConstantForFiveAndFiftyClaims() throws Exception {
        for (int i = 0; i < 5; i++) {
            createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
                ClaimStatus.UNDER_REVIEW, "1000", "100", "100");
        }
        int fiveClaimStatementCount = countCaseloadRequestStatements();

        clearFixtures();
        for (int i = 0; i < 50; i++) {
            createFixture(ADJUSTER_1, "US", "MOTOR", "USD",
                ClaimStatus.UNDER_REVIEW, "1000", "100", "100");
        }
        int fiftyClaimStatementCount = countCaseloadRequestStatements();

        assertThat(fiveClaimStatementCount).isPositive();
        assertThat(fiftyClaimStatementCount).isEqualTo(fiveClaimStatementCount);
    }

    private int countCaseloadRequestStatements() throws Exception {
        sqlStatementCounter.reset();
        mockMvc.perform(get("/api/v1/adjusters/me/caseload")
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk());
        return sqlStatementCounter.count();
    }

    private void clearFixtures() {
        jdbcTemplate.execute(
            "TRUNCATE TABLE idempotency_record, payment, claim_event, document, "
                + "repairer_message, outbox_message, claim, claimant, policy, adjuster "
                + "RESTART IDENTITY CASCADE"
        );
        jdbcTemplate.update(
            "insert into adjuster(id,name) values (?, 'Adjuster One'), (?, 'Adjuster Two')",
            ADJUSTER_1,
            ADJUSTER_2
        );
    }

    private Fixture createFixture(
        UUID adjusterId,
        String market,
        String type,
        String currency,
        ClaimStatus status,
        String reserve,
        String paid,
        String pending
    ) {
        UUID claimId = UUID.randomUUID();
        UUID claimantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        jdbcTemplate.update(
            "insert into adjuster(id,name) values (?, ?) on conflict(id) do nothing",
            adjusterId,
            "Adjuster"
        );
        jdbcTemplate.update(
            "insert into claimant(id,name,contact) values (?, ?, ?)",
            claimantId,
            "Claimant " + claimId,
            "claimant@example.com"
        );
        jdbcTemplate.update(
            "insert into policy(id,coverage_limit,deductible,currency,effective_from,effective_to) "
                + "values (?, 1500, 250, ?, '2024-01-01', '2027-12-31')",
            policyId,
            currency
        );
        jdbcTemplate.update(
            "insert into claim(id,type,market,status,loss_date,reported_date,"
                + "assigned_adjuster_id,reserve_amount,currency,version,claimant_id,policy_id) "
                + "values (?, ?, ?, ?, '2025-06-15', '2026-10-15 09:00:00+00', ?, ?, ?, 1, ?, ?)",
            claimId,
            type,
            market,
            status.name(),
            adjusterId,
            new BigDecimal(reserve),
            currency,
            claimantId,
            policyId
        );
        jdbcTemplate.update(
            "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) "
                + "values (?, ?, ?, 'PAID', ?, '2026-11-01 10:00:00+00', '2026-11-02 10:00:00+00')",
            UUID.randomUUID(),
            claimId,
            new BigDecimal(paid),
            currency
        );
        if (new BigDecimal(pending).compareTo(BigDecimal.ZERO) > 0) {
            jdbcTemplate.update(
                "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) "
                    + "values (?, ?, ?, 'PENDING', ?, '2026-11-10 10:00:00+00', NULL)",
                UUID.randomUUID(),
                claimId,
                new BigDecimal(pending),
                currency
            );
        }
        return new Fixture(claimId);
    }

    private record Fixture(UUID claimId) {
    }
}
