package com.protectyou.claims.claims;

import com.protectyou.claims.AbstractPostgresIntegrationTest;
import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.AdjusterRepository;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.PaymentStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.Random.class)
class ClaimFinancialsIntegrationTest extends AbstractPostgresIntegrationTest {
    private static final UUID ADJUSTER_1 =
        UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ADJUSTER_2 =
        UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AdjusterRepository adjusterRepository;
    @Autowired
    private ClaimRepository claimRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private ClaimEventRepository claimEventRepository;
    @Autowired
    private ClaimFinancialsFacade financialsFacade;
    @Autowired
    private ObjectMapper objectMapper;
    @MockitoSpyBean
    private ClaimFinancialsMapper financialsMapperSpy;

    @BeforeEach
    void resetClaimRows() {
        jdbcTemplate.execute(
            "TRUNCATE TABLE idempotency_record, payment, claim_event, document, repairer_message, "
                + "outbox_message, claim, claimant, policy, adjuster RESTART IDENTITY CASCADE"
        );
        jdbcTemplate.update(
            "insert into adjuster(id,name) values (?, 'Alex Morgan'), (?, 'Jordan Lee'), (?, 'Samira Patel')",
            ADJUSTER_1,
            ADJUSTER_2,
            UUID.fromString("00000000-0000-4000-8000-000000000003")
        );
    }

    @AfterEach
    void resetSpy() {
        reset(financialsMapperSpy);
    }

    @Test
    void reserveUpdateIsVersionedAuditedAndIdempotentlyReplayed() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");
        String key = "reserve-" + fixture.claimId();
        String requestBody = "{\"reserve_amount\":\"900\"}";

        MvcResult first = mockMvc.perform(put("/api/v1/claims/{id}/reserve", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(requestBody))
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"2\""))
            .andExpect(jsonPath("$.reserve_amount").value("900"))
            .andExpect(jsonPath("$.paid").value("200"))
            .andExpect(jsonPath("$.outstanding_reserve").value("700"))
            .andExpect(jsonPath("$.committed").value("100"))
            .andExpect(jsonPath("$.currency").value("USD"))
            .andExpect(jsonPath("$.version").value(2))
            .andReturn();

        MvcResult replay = mockMvc.perform(put("/api/v1/claims/{id}/reserve", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(requestBody))
            .andExpect(status().isOk())
            .andReturn();

        assertThat(replay.getResponse().getContentAsString())
            .isEqualTo(first.getResponse().getContentAsString());
        assertThat(replay.getResponse().getHeader("ETag"))
            .isEqualTo(first.getResponse().getHeader("ETag"));
        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from claim_event where claim_id=? and event_type='RESERVE_UPDATED'",
            Integer.class,
            fixture.claimId()
        )).isEqualTo(1);
        assertThat(countIdempotency(key)).isEqualTo(1);
    }

    @Test
    void reserveRejectsBelowObligationsAndStaleVersion() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");

        mockMvc.perform(put("/api/v1/claims/{id}/reserve", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "reserve-too-low-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"reserve_amount\":\"299\"}"))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(put("/api/v1/claims/{id}/reserve", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"8\"")
                .header("Idempotency-Key", "reserve-stale-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"reserve_amount\":\"900\"}"))
            .andExpect(status().isPreconditionFailed())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.current_version").value(1));

        assertThat(claimRepository.findById(fixture.claimId()).orElseThrow().getVersion()).isEqualTo(1);
        assertThat(countIdempotency("reserve-too-low-" + fixture.claimId())).isZero();
        assertThat(countIdempotency("reserve-stale-" + fixture.claimId())).isZero();
    }

    @Test
    void paymentCreationIsPendingVersionedReplayedAndListed() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");
        String key = "payment-create-" + fixture.claimId();
        String requestBody = "{\"amount\":\"50.25\",\"currency\":\"USD\"}";

        MvcResult first = mockMvc.perform(post("/api/v1/claims/{id}/payments", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(requestBody))
            .andExpect(status().isCreated())
            .andExpect(header().string("ETag", "\"2\""))
            .andExpect(jsonPath("$.amount").value("50.25"))
            .andExpect(jsonPath("$.currency").value("USD"))
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.paid_at").value(org.hamcrest.Matchers.nullValue()))
            .andReturn();

        MvcResult replay = mockMvc.perform(post("/api/v1/claims/{id}/payments", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(requestBody))
            .andExpect(status().isCreated())
            .andReturn();
        assertThat(replay.getResponse().getContentAsString())
            .isEqualTo(first.getResponse().getContentAsString());
        assertThat(replay.getResponse().getHeader("ETag"))
            .isEqualTo(first.getResponse().getHeader("ETag"));
        assertThat(countIdempotency(key)).isEqualTo(1);
        assertThat(claimRepository.findById(fixture.claimId()).orElseThrow().getVersion()).isEqualTo(2);

        mockMvc.perform(get("/api/v1/claims/{id}/payments", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void paymentCreationRejectsZeroWrongCurrencyAndReserveOverflow() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");

        assertPaymentCreateRejected(fixture, "0", "USD", "zero-payment");
        assertPaymentCreateRejected(fixture, "50", "EUR", "wrong-currency");
        assertPaymentCreateRejected(fixture, "701", "USD", "reserve-overflow");

        assertThat(paymentRepository.findByClaimId(fixture.claimId())).hasSize(2);
        assertThat(claimRepository.findById(fixture.claimId()).orElseThrow().getVersion()).isEqualTo(1);
    }

    @Test
    void paymentStatusTransitionsOnlyPendingAndSetsPaidAt() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");
        String key = "mark-paid-" + fixture.claimId();
        String body = "{\"status\":\"PAID\"}";
        MvcResult first = mockMvc.perform(post(
                "/api/v1/claims/{id}/payments/{paymentId}/status",
                fixture.claimId(),
                fixture.pendingPaymentId()
            )
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(body))
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"2\""))
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.paid_at").isNotEmpty())
            .andReturn();

        MvcResult replay = mockMvc.perform(post(
                "/api/v1/claims/{id}/payments/{paymentId}/status",
                fixture.claimId(),
                fixture.pendingPaymentId()
            )
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(body))
            .andExpect(status().isOk())
            .andReturn();
        assertThat(replay.getResponse().getContentAsString())
            .isEqualTo(first.getResponse().getContentAsString());
        assertThat(replay.getResponse().getHeader("ETag"))
            .isEqualTo(first.getResponse().getHeader("ETag"));

        mockMvc.perform(post(
                "/api/v1/claims/{id}/payments/{paymentId}/status",
                fixture.claimId(),
                fixture.pendingPaymentId()
            )
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"2\"")
                .header("Idempotency-Key", "second-status-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"CANCELLED\"}"))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        Claim claim = claimRepository.findById(fixture.claimId()).orElseThrow();
        Payment paid = paymentRepository.findById(fixture.pendingPaymentId()).orElseThrow();
        assertThat(claim.getVersion()).isEqualTo(2);
        assertThat(paid.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(paid.getPaidAt()).isNotNull();
    }

    @Test
    void cancelledPaymentKeepsPaidAtNullAndDetailUsesSharedExposure() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");
        mockMvc.perform(post(
                "/api/v1/claims/{id}/payments/{paymentId}/status",
                fixture.claimId(),
                fixture.pendingPaymentId()
            )
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "cancel-payment-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"CANCELLED\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.paid_at").value(org.hamcrest.Matchers.nullValue()));

        Payment cancelled = paymentRepository.findById(fixture.pendingPaymentId()).orElseThrow();
        assertThat(cancelled.getPaidAt()).isNull();

        mockMvc.perform(get("/api/v1/claims/{id}", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.financials.paid").value("200"))
            .andExpect(jsonPath("$.financials.committed").value("0"))
            .andExpect(jsonPath("$.financials.outstanding_reserve").value("800"))
            .andExpect(jsonPath("$.financials.coverage_limit").value("1500"))
            .andExpect(jsonPath("$.financials.reserve_amount").value("1000"))
            .andExpect(jsonPath("$.financials.currency").value("USD"))
            .andExpect(jsonPath("$.financials.exposure").doesNotExist());
    }

    @Test
    void closedAndRejectedClaimsRejectFinancialWrites() throws Exception {
        for (ClaimStatus status : new ClaimStatus[]{ClaimStatus.CLOSED, ClaimStatus.REJECTED}) {
            Fixture fixture = createFixture(status, "400", "400", "0");
            mockMvc.perform(put("/api/v1/claims/{id}/reserve", fixture.claimId())
                    .header("X-Adjuster-Id", ADJUSTER_1)
                    .header("If-Match", "\"1\"")
                    .header("Idempotency-Key", "terminal-reserve-" + fixture.claimId())
                    .contentType("application/json")
                    .content("{\"reserve_amount\":\"500\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

            assertPaymentCreateRejected(fixture, "10", "USD", "terminal-payment");
            mockMvc.perform(post(
                    "/api/v1/claims/{id}/payments/{paymentId}/status",
                    fixture.claimId(),
                    fixture.paidPaymentId()
                )
                    .header("X-Adjuster-Id", ADJUSTER_1)
                    .header("If-Match", "\"1\"")
                    .header("Idempotency-Key", "terminal-status-" + fixture.claimId())
                    .contentType("application/json")
                    .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

            assertThat(claimRepository.findById(fixture.claimId()).orElseThrow().getVersion()).isEqualTo(1);
        }
    }

    @Test
    void financialWriteRollsBackPaymentEventVersionAndIdempotencyOnFailure() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");
        long eventCount = claimEventRepository.count();
        int paymentCount = paymentRepository.findByClaimId(fixture.claimId()).size();
        long idempotencyCount = jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record",
            Long.class
        );

        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("forced failure after claim version update");
        }).when(financialsMapperSpy).map(any(Payment.class));

        assertThatThrownBy(() -> financialsFacade.createPayment(
            fixture.claimId(),
            "\"1\"",
            "rollback-payment-" + fixture.claimId(),
            fixture.adjuster(),
            new ClaimDtos.PaymentCreateRequest("50", "USD")
        )).isInstanceOf(IllegalStateException.class)
            .hasMessage("forced failure after claim version update");

        reset(financialsMapperSpy);
        Claim claim = claimRepository.findById(fixture.claimId()).orElseThrow();
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
        assertThat(claim.getVersion()).isEqualTo(1);
        assertThat(claim.getReserveAmount()).isEqualByComparingTo("1000");
        assertThat(paymentRepository.findByClaimId(fixture.claimId())).hasSize(paymentCount);
        assertThat(claimEventRepository.count()).isEqualTo(eventCount);
        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record",
            Long.class
        )).isEqualTo(idempotencyCount);
    }

    @Test
    void financialWritesEnforceOwnershipAndRequiredHeaders() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "200", "100");

        mockMvc.perform(put("/api/v1/claims/{id}/reserve", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_2)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "wrong-owner-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"reserve_amount\":\"900\"}"))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(post("/api/v1/claims/{id}/payments", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("Idempotency-Key", "missing-if-match-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"amount\":\"10\",\"currency\":\"USD\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(post("/api/v1/claims/{id}/payments", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .contentType("application/json")
                .content("{\"amount\":\"10\",\"currency\":\"USD\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(get("/api/v1/claims/{id}/payments", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_2))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    private void assertPaymentCreateRejected(
        Fixture fixture,
        String amount,
        String currency,
        String keySuffix
    ) throws Exception {
        mockMvc.perform(post("/api/v1/claims/{id}/payments", fixture.claimId())
                .header("X-Adjuster-Id", ADJUSTER_1)
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", keySuffix + "-" + fixture.claimId())
                .contentType("application/json")
                .content(objectMapper.writeValueAsString(
                    new ClaimDtos.PaymentCreateRequest(amount, currency)
                )))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    private Fixture createFixture(
        ClaimStatus status,
        String reserve,
        String paid,
        String pending
    ) {
        UUID claimId = UUID.randomUUID();
        UUID claimantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        Adjuster adjuster = adjusterRepository.findById(ADJUSTER_1).orElseThrow();

        jdbcTemplate.update(
            "insert into claimant(id,name,contact) values (?, ?, ?)",
            claimantId,
            "Financial claimant " + claimId,
            "financial@example.com"
        );
        jdbcTemplate.update(
            "insert into policy(id,coverage_limit,deductible,currency,effective_from,effective_to) "
                + "values (?, 1500, 250, 'USD', '2024-01-01', '2027-12-31')",
            policyId
        );
        jdbcTemplate.update(
            "insert into claim(id,type,market,status,loss_date,reported_date,assigned_adjuster_id,"
                + "reserve_amount,currency,version,claimant_id,policy_id) "
                + "values (?, 'MOTOR', 'US', ?, '2025-06-15', '2026-10-15 09:00:00+00', ?, ?, "
                + "'USD', 1, ?, ?)",
            claimId,
            status.name(),
            adjuster.getId(),
            new BigDecimal(reserve),
            claimantId,
            policyId
        );

        UUID paidPaymentId = null;
        if (new BigDecimal(paid).signum() > 0) {
            paidPaymentId = UUID.randomUUID();
            jdbcTemplate.update(
                "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) "
                    + "values (?, ?, ?, 'PAID', 'USD', ?, ?)",
                paidPaymentId,
                claimId,
                new BigDecimal(paid),
                OffsetDateTime.now().minusDays(2),
                OffsetDateTime.now().minusDays(1)
            );
        }
        UUID pendingPaymentId = null;
        if (new BigDecimal(pending).signum() > 0) {
            pendingPaymentId = UUID.randomUUID();
            jdbcTemplate.update(
                "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) "
                    + "values (?, ?, ?, 'PENDING', 'USD', ?, NULL)",
                pendingPaymentId,
                claimId,
                new BigDecimal(pending),
                OffsetDateTime.now().minusDays(1)
            );
        }
        return new Fixture(claimId, adjuster, paidPaymentId, pendingPaymentId);
    }

    private int countIdempotency(String key) {
        return jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record where key=?",
            Integer.class,
            key
        );
    }

    private record Fixture(
        UUID claimId,
        Adjuster adjuster,
        UUID paidPaymentId,
        UUID pendingPaymentId
    ) {
    }
}
