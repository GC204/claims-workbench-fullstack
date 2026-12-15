package com.protectyou.claims.claims;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.AdjusterRepository;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.AbstractPostgresIntegrationTest;
import com.protectyou.claims.shared.exception.DomainRuleException;
import com.protectyou.claims.shared.exception.ForbiddenException;
import com.protectyou.claims.shared.exception.IllegalTransitionException;
import com.protectyou.claims.shared.exception.NotFoundException;
import com.protectyou.claims.shared.exception.VersionConflictException;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import com.protectyou.claims.shared.ProblemDetailsAdvice;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.CyclicBarrier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest
@TestMethodOrder(MethodOrderer.Random.class)
@AutoConfigureMockMvc
class ClaimStatusIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private ClaimStatusService statusService;
    @Autowired
    private ClaimStatusFacade statusFacade;
    @Autowired
    private AdjusterRepository adjusterRepository;
    @Autowired
    private ClaimRepository claimRepository;
    @Autowired
    private ClaimEventRepository claimEventRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ProblemDetailsAdvice problemDetailsAdvice;
    @MockitoSpyBean
    private ClaimEventRepository claimEventRepositorySpy;

    @BeforeEach
    void resetClaims() {
        resetClaimRows();
    }

    @AfterEach
    void resetSpy() {
        reset(claimEventRepositorySpy);
    }

    @Test
    void transitionWritesClaimAndEventAtomicallyAndBumpsVersion() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        Claim before = claimRepository.findById(fixture.claimId()).orElseThrow();
        long beforeVersion = before.getVersion();
        long eventCount = claimEventRepository.count();

        ClaimDtos.ClaimStatusChange response = statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            "atomic-" + fixture.claimId(),
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        );

        Claim after = claimRepository.findById(fixture.claimId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(after.getVersion()).isGreaterThan(beforeVersion);
        assertThat(claimEventRepository.count()).isEqualTo(eventCount + 1);
        assertThat(response.version()).isEqualTo(after.getVersion());
    }

    @Test
    void repositorySpyRollbackLeavesClaimEventAndIdempotencyUnchanged() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        Claim before = claimRepository.findById(fixture.claimId()).orElseThrow();
        long beforeVersion = before.getVersion();
        long eventCount = claimEventRepository.count();
        long idempotencyCount = countIdempotency();

        doAnswer(invocation -> {
            ClaimEvent event = invocation.getArgument(0);
            claimRepository.saveAndFlush(event.getClaim());
            jdbcTemplate.update(
                "insert into claim_event(id,claim_id,event_type,payload,occurred_at,actor_adjuster_id) values (?, ?, ?, ?::jsonb, ?, ?)",
                event.getId(),
                event.getClaim().getId(),
                event.getEventType(),
                "{\"from\":\"UNDER_REVIEW\",\"to\":\"APPROVED\"}",
                event.getOccurredAt(),
                event.getActorAdjuster().getId()
            );
            throw new IllegalStateException("forced repository failure");
        }).when(claimEventRepositorySpy).save(any(ClaimEvent.class));

        assertThatThrownBy(() -> statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            "rollback-" + fixture.claimId(),
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        )).isInstanceOf(IllegalStateException.class);

        reset(claimEventRepositorySpy);
        Claim after = claimRepository.findById(fixture.claimId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(before.getStatus());
        assertThat(after.getVersion()).isEqualTo(beforeVersion);
        assertThat(after.getReserveAmount()).isEqualByComparingTo(before.getReserveAmount());
        assertThat(claimEventRepository.count()).isEqualTo(eventCount);
        assertThat(countIdempotency()).isEqualTo(idempotencyCount);
    }

    @Test
    void staleVersionReturns412() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        assertThatThrownBy(() -> statusService.changeStatus(
            fixture.claimId(),
            "\"999\"",
            "stale-" + fixture.claimId(),
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        )).isInstanceOf(VersionConflictException.class);
    }

    @Test
    void concurrentStaleSameKeyBothReturn412AndCorrectRetrySucceeds() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        String key = "stale-concurrent-" + fixture.claimId();
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Object> call = () -> {
            barrier.await();
            try {
                return statusFacade.changeStatus(
                    fixture.claimId(),
                    "\"999\"",
                    key,
                    fixture.adjuster(),
                    new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
                );
            } catch (RuntimeException exception) {
                return exception;
            }
        };

        try {
            Future<Object> first = pool.submit(call);
            Future<Object> second = pool.submit(call);
            Object one = first.get();
            Object two = second.get();

            assertThat(one).isInstanceOf(VersionConflictException.class);
            assertThat(two).isInstanceOf(VersionConflictException.class);
        } finally {
            pool.shutdown();
        }

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record where key=?",
            Integer.class,
            key
        )).isZero();

        ClaimDtos.ClaimStatusChange retry = statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            key,
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        );
        assertThat(retry.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(claimEventRepository.count()).isEqualTo(1);
    }

    @Test
    void objectOptimisticLockMapsTo412WithCurrentVersion() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/v1/claims/" + fixture.claimId() + "/status");
        var exception = new ObjectOptimisticLockingFailureException(
            Claim.class,
            fixture.claimId()
        );
        var response = problemDetailsAdvice.handleObjectOptimisticLock(exception, request);
        assertThat(response.getStatusCode().value()).isEqualTo(412);
        assertThat(response.getHeaders().getContentType().toString())
            .startsWith("application/problem+json");
        assertThat(response.getBody().currentVersion()).isEqualTo(1);
    }

    @Test
    void staleFailureKeyCanBeRetriedWithCorrectVersion() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        String key = "stale-retry-" + fixture.claimId();

        assertThatThrownBy(() -> statusFacade.changeStatus(
            fixture.claimId(),
            "\"999\"",
            key,
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        )).isInstanceOf(VersionConflictException.class);

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record where key=?",
            Integer.class,
            key
        )).isZero();

        ClaimDtos.ClaimStatusChange retry = statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            key,
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        );
        assertThat(retry.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(claimEventRepository.count()).isEqualTo(1);
    }

    @Test
    void illegalFailureKeyCanBeReusedWithLegalBody() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        String key = "illegal-retry-" + fixture.claimId();

        assertThatThrownBy(() -> statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            key,
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.CLOSED, null)
        )).isInstanceOf(IllegalTransitionException.class);

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record where key=?",
            Integer.class,
            key
        )).isZero();

        ClaimDtos.ClaimStatusChange retry = statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            key,
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        );
        assertThat(retry.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(claimEventRepository.count()).isEqualTo(1);
    }

    @Test
    void idempotentReplayAndDifferentBody() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        long eventCount = claimEventRepository.count();
        var request = new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null);

        var first = statusFacade.changeStatus(
            fixture.claimId(), "\"1\"", "replay-" + fixture.claimId(), fixture.adjuster(), request
        );
        var replay = statusFacade.changeStatus(
            fixture.claimId(), "\"1\"", "replay-" + fixture.claimId(), fixture.adjuster(), request
        );

        assertThat(replay).isEqualTo(first);
        assertThat(claimEventRepository.count()).isEqualTo(eventCount + 1);
        assertThatThrownBy(() -> statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            "replay-" + fixture.claimId(),
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.REJECTED, "different")
        )).isInstanceOf(DomainRuleException.class);
    }

    @Test
    void replayResponseBodyAndEtagAreIdenticalAndContractNamed() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        String body = "{\"status\":\"APPROVED\",\"note\":null}";
        String key = "http-replay-" + fixture.claimId();

        MvcResult first = mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(body))
            .andExpect(status().isOk())
            .andReturn();

        MvcResult replay = mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content(body))
            .andExpect(status().isOk())
            .andReturn();

        assertThat(replay.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        assertThat(replay.getResponse().getHeader("ETag")).isEqualTo(first.getResponse().getHeader("ETag"));
        JsonNode json = objectMapper.readTree(first.getResponse().getContentAsString());
        assertThat(json.has("allowed_next_statuses")).isTrue();
        assertThat(json.has("allowed_transitions")).isFalse();
    }

    @Test
    void failedPostReleasesKeyForStaleAndIllegalRetries() throws Exception {
        Fixture stale = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        String staleKey = "failed-stale-" + stale.claimId();
        mockMvc.perform(post("/api/v1/claims/{id}/status", stale.claimId())
                .header("X-Adjuster-Id", stale.adjuster().getId())
                .header("If-Match", "\"999\"")
                .header("Idempotency-Key", staleKey)
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isPreconditionFailed())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record where key=?",
            Integer.class,
            staleKey
        )).isZero();
        mockMvc.perform(post("/api/v1/claims/{id}/status", stale.claimId())
                .header("X-Adjuster-Id", stale.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", staleKey)
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"2\""));

        Fixture illegal = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        String illegalKey = "failed-illegal-" + illegal.claimId();
        mockMvc.perform(post("/api/v1/claims/{id}/status", illegal.claimId())
                .header("X-Adjuster-Id", illegal.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", illegalKey)
                .contentType("application/json")
                .content("{\"status\":\"CLOSED\",\"note\":null}"))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.allowed_transitions").isArray());
        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from idempotency_record where key=?",
            Integer.class,
            illegalKey
        )).isZero();
        mockMvc.perform(post("/api/v1/claims/{id}/status", illegal.claimId())
                .header("X-Adjuster-Id", illegal.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", illegalKey)
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"2\""));
    }

    @Test
    void illegalMoveAndRejectedWithoutNoteAndPendingClose() {
        Fixture illegal = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        assertThatThrownBy(() -> statusService.changeStatus(
            illegal.claimId(), "\"1\"", "illegal-" + illegal.claimId(), illegal.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.CLOSED, null)
        )).isInstanceOf(IllegalTransitionException.class);

        Fixture rejected = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        assertThatThrownBy(() -> statusFacade.changeStatus(
            rejected.claimId(), "\"1\"", "reject-" + rejected.claimId(), rejected.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.REJECTED, null)
        )).isInstanceOf(DomainRuleException.class);

        Fixture pending = createFixture(ClaimStatus.APPROVED, "1000", "300", "200", 1);
        ClaimDtos.ClaimStatusChange settled = statusFacade.changeStatus(
            pending.claimId(), "\"1\"", "settle-pending-" + pending.claimId(), pending.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.SETTLED, null)
        );
        assertThatThrownBy(() -> statusFacade.changeStatus(
            pending.claimId(), "\"" + settled.version() + "\"", "pending-close-" + pending.claimId(), pending.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.CLOSED, null)
        )).isInstanceOf(DomainRuleException.class)
            .hasMessageContaining("pay or cancel pending payments first");
    }

    @Test
    void closeReleasesReserveAndReopenPreservesPaidAndExposure() {
        Fixture fixture = createFixture(ClaimStatus.APPROVED, "1000", "400", "0", 1);
        jdbcTemplate.update("update payment set status='PAID', paid_at=? where claim_id=?",
            OffsetDateTime.now(), fixture.claimId());

        ClaimDtos.ClaimStatusChange settled = statusFacade.changeStatus(
            fixture.claimId(), "\"1\"", "settle-" + fixture.claimId(), fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.SETTLED, null)
        );
        statusFacade.changeStatus(
            fixture.claimId(), "\"" + settled.version() + "\"", "close-" + fixture.claimId(), fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.CLOSED, null)
        );
        String reserveReleased = jdbcTemplate.queryForObject(
            "select payload->>'reserve_released' from claim_event where claim_id=? order by occurred_at desc limit 1",
            String.class,
            fixture.claimId()
        );
        String reserveEventType = jdbcTemplate.queryForObject(
            "select event_type from claim_event where claim_id=? order by occurred_at desc limit 1",
            String.class,
            fixture.claimId()
        );
        assertThat(reserveEventType).isEqualTo("RESERVE_RELEASED");
        assertThat(reserveReleased).isEqualTo("600");
        Claim closed = claimRepository.findById(fixture.claimId()).orElseThrow();
        BigDecimal paidBefore = jdbcTemplate.queryForObject(
            "select coalesce(sum(amount),0) from payment where claim_id=? and status='PAID'",
            BigDecimal.class, fixture.claimId()
        );

        ClaimDtos.ClaimStatusChange reopened = statusFacade.changeStatus(
            fixture.claimId(), "\"" + closed.getVersion() + "\"", "reopen-" + fixture.claimId(), fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.REOPENED, null)
        );

        Claim after = claimRepository.findById(fixture.claimId()).orElseThrow();
        BigDecimal paid = jdbcTemplate.queryForObject(
            "select coalesce(sum(amount),0) from payment where claim_id=? and status='PAID'",
            BigDecimal.class, fixture.claimId()
        );
        BigDecimal pending = jdbcTemplate.queryForObject(
            "select coalesce(sum(amount),0) from payment where claim_id=? and status='PENDING'",
            BigDecimal.class, fixture.claimId()
        );
        assertThat(after.getReserveAmount()).isEqualByComparingTo(paidBefore);
        assertThat(after.getReserveAmount().subtract(paid).max(BigDecimal.ZERO)).isEqualByComparingTo("0");
        assertThat(paid.add(pending).compareTo(after.getReserveAmount())).isLessThanOrEqualTo(0);
        assertThat(reopened.status()).isEqualTo(ClaimStatus.REOPENED);
    }

    @Test
    void rejectingWithNoteReleasesReserveAndAuditsBothChanges() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "400", "0", 1);
        ClaimDtos.ClaimStatusChange response = statusFacade.changeStatus(
            fixture.claimId(),
            "\"1\"",
            "reject-with-note-" + fixture.claimId(),
            fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.REJECTED, "Not covered")
        );

        Claim rejected = claimRepository.findById(fixture.claimId()).orElseThrow();
        assertThat(response.status()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(rejected.getReserveAmount()).isEqualByComparingTo("400");
        assertThat(jdbcTemplate.queryForObject(
            "select payload->>'note' from claim_event where claim_id=? "
                + "and event_type='CLAIM_STATUS_CHANGED'",
            String.class,
            fixture.claimId()
        )).isEqualTo("Not covered");
        assertThat(jdbcTemplate.queryForObject(
            "select payload->>'reserve_released' from claim_event where claim_id=? "
                + "and event_type='RESERVE_RELEASED'",
            String.class,
            fixture.claimId()
        )).isEqualTo("600");
    }

    @Test
    void pendingCloseChangesNothing() {
        Fixture fixture = createFixture(ClaimStatus.APPROVED, "1000", "300", "200", 1);
        Claim before = claimRepository.findById(fixture.claimId()).orElseThrow();
        ClaimDtos.ClaimStatusChange settled = statusFacade.changeStatus(
            fixture.claimId(), "\"1\"", "settle-pending-change-" + fixture.claimId(), fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.SETTLED, null)
        );
        before = claimRepository.findById(fixture.claimId()).orElseThrow();
        long events = claimEventRepository.count();

        assertThatThrownBy(() -> statusFacade.changeStatus(
            fixture.claimId(), "\"" + settled.version() + "\"", "pending-" + fixture.claimId(), fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.CLOSED, null)
        )).isInstanceOf(DomainRuleException.class)
            .hasMessage("pay or cancel pending payments first");

        Claim after = claimRepository.findById(fixture.claimId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(before.getStatus());
        assertThat(after.getReserveAmount()).isEqualByComparingTo(before.getReserveAmount());
        assertThat(claimEventRepository.count()).isEqualTo(events);
        Integer pendingCount = jdbcTemplate.queryForObject(
            "select count(*) from payment where claim_id=? and status='PENDING'",
            Integer.class,
            fixture.claimId()
        );
        assertThat(pendingCount).isEqualTo(1);
    }

    @Test
    void httpGetClaimAndStatusErrorsAndSuccess() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);

        mockMvc.perform(get("/api/v1/claims/{id}", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId()))
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"1\""));

        mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "http-success-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"2\""));

        mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "http-stale-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isPreconditionFailed())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.current_version").value(2));

        mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("If-Match", "\"2\"")
                .header("Idempotency-Key", "http-illegal-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"CLOSED\",\"note\":null}"))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.allowed_transitions").isArray());
    }

    @Test
    void httpMissingHeadersUnauthorizedForbiddenAndNotFoundProblems() throws Exception {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);

        mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("Idempotency-Key", "missing-if-match-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("If-Match", "\"1\"")
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "missing-adjuster-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(post("/api/v1/claims/{id}/status", fixture.claimId())
                .header("X-Adjuster-Id", "00000000-0000-4000-8000-000000000002")
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "forbidden-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(post("/api/v1/claims/{id}/status", UUID.randomUUID())
                .header("X-Adjuster-Id", fixture.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "not-found-" + fixture.claimId())
                .contentType("application/json")
                .content("{\"status\":\"APPROVED\",\"note\":null}"))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void httpRejectedAndPendingCloseAreUnprocessable() throws Exception {
        Fixture rejected = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        mockMvc.perform(post("/api/v1/claims/{id}/status", rejected.claimId())
                .header("X-Adjuster-Id", rejected.adjuster().getId())
                .header("If-Match", "\"1\"")
                .header("Idempotency-Key", "http-reject-" + rejected.claimId())
                .contentType("application/json")
                .content("{\"status\":\"REJECTED\",\"note\":null}"))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        Fixture pending = createFixture(ClaimStatus.APPROVED, "1000", "300", "200", 1);
        ClaimDtos.ClaimStatusChange settled = statusFacade.changeStatus(
            pending.claimId(), "\"1\"", "http-settle-" + pending.claimId(), pending.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.SETTLED, null)
        );
        mockMvc.perform(post("/api/v1/claims/{id}/status", pending.claimId())
                .header("X-Adjuster-Id", pending.adjuster().getId())
                .header("If-Match", "\"" + settled.version() + "\"")
                .header("Idempotency-Key", "http-pending-close-" + pending.claimId())
                .contentType("application/json")
                .content("{\"status\":\"CLOSED\",\"note\":null}"))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.detail").value("pay or cancel pending payments first"));
    }

    @Test
    void forbiddenAndNotFound() {
        Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
        Adjuster other = adjusterRepository.findById(UUID.fromString("00000000-0000-4000-8000-000000000002")).orElseThrow();

        assertThatThrownBy(() -> statusFacade.changeStatus(
            fixture.claimId(), "\"1\"", "forbidden-" + fixture.claimId(), other,
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        )).isInstanceOf(ForbiddenException.class);

        assertThatThrownBy(() -> statusFacade.changeStatus(
            UUID.randomUUID(), "\"1\"", "missing-" + UUID.randomUUID(), fixture.adjuster(),
            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
        )).isInstanceOf(NotFoundException.class);
    }

    @Test
    void sameIdempotencyKeyConcurrentBothGetSameSuccessfulResponse() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int iteration = 0; iteration < 20; iteration++) {
                int iterationValue = iteration;
                resetClaimRows();
                Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
                String key = "concurrent-key-" + iteration + "-" + fixture.claimId();
                long eventCountBefore = claimEventRepository.count();
                CyclicBarrier barrier = new CyclicBarrier(2);

                Callable<Object> call = () -> {
                    barrier.await();
                    try {
                        return statusFacade.changeStatus(
                            fixture.claimId(), "\"1\"", key, fixture.adjuster(),
                            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
                        );
                    } catch (RuntimeException exception) {
                        return exception;
                    }
                };

                Future<Object> first = pool.submit(call);
                Future<Object> second = pool.submit(call);
                Object one = first.get();
                Object two = second.get();

                assertThat(one).isInstanceOf(ClaimDtos.ClaimStatusChange.class);
                assertThat(two).isInstanceOf(ClaimDtos.ClaimStatusChange.class);
                ClaimDtos.ClaimStatusChange firstResponse = (ClaimDtos.ClaimStatusChange) one;
                ClaimDtos.ClaimStatusChange secondResponse = (ClaimDtos.ClaimStatusChange) two;
                assertThat(secondResponse).isEqualTo(firstResponse);

                Claim finalClaim = claimRepository.findById(fixture.claimId()).orElseThrow();
                assertThat(finalClaim.getVersion()).isEqualTo(2);
                assertThat(claimEventRepository.count()).isEqualTo(eventCountBefore + 1);
                Integer keyRecords = jdbcTemplate.queryForObject(
                    "select count(*) from idempotency_record where key=?",
                    Integer.class,
                    key
                );
                assertThat(keyRecords).isEqualTo(1);
            }
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void differentIdempotencyKeysSameVersionOneSucceedsAndOnePreconditionFails() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int iteration = 0; iteration < 20; iteration++) {
                int iterationValue = iteration;
                resetClaimRows();
                Fixture fixture = createFixture(ClaimStatus.UNDER_REVIEW, "1000", "300", "200", 1);
                long eventCountBefore = claimEventRepository.count();
                CyclicBarrier barrier = new CyclicBarrier(2);

                Callable<Object> callOne = () -> {
                    barrier.await();
                    try {
                        return statusFacade.changeStatus(
                            fixture.claimId(), "\"1\"", "key-one-" + iterationValue + "-" + fixture.claimId(), fixture.adjuster(),
                            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
                        );
                    } catch (RuntimeException exception) {
                        return exception;
                    }
                };
                Callable<Object> callTwo = () -> {
                    barrier.await();
                    try {
                        return statusFacade.changeStatus(
                            fixture.claimId(), "\"1\"", "key-two-" + iterationValue + "-" + fixture.claimId(), fixture.adjuster(),
                            new ClaimDtos.ClaimStatusChangeRequest(ClaimStatus.APPROVED, null)
                        );
                    } catch (RuntimeException exception) {
                        return exception;
                    }
                };

                Future<Object> first = pool.submit(callOne);
                Future<Object> second = pool.submit(callTwo);
                Object one = first.get();
                Object two = second.get();

                int successes = (one instanceof ClaimDtos.ClaimStatusChange ? 1 : 0)
                    + (two instanceof ClaimDtos.ClaimStatusChange ? 1 : 0);
                int conflicts = (one instanceof VersionConflictException ? 1 : 0)
                    + (two instanceof VersionConflictException ? 1 : 0);
                assertThat(successes).isEqualTo(1);
                assertThat(conflicts).isEqualTo(1);

                Claim finalClaim = claimRepository.findById(fixture.claimId()).orElseThrow();
                assertThat(finalClaim.getVersion()).isEqualTo(2);
                assertThat(claimEventRepository.count()).isEqualTo(eventCountBefore + 1);
            }
        } finally {
            pool.shutdown();
        }
    }

    private Fixture createFixture(
        ClaimStatus status,
        String reserve,
        String paid,
        String pending,
        int adjusterNumber
    ) {
        UUID claimId = UUID.randomUUID();
        UUID claimantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        Adjuster adjuster = adjusterRepository.findById(
            UUID.fromString("00000000-0000-4000-8000-00000000000" + adjusterNumber)
        ).orElseThrow();

        jdbcTemplate.update("insert into claimant(id,name,contact) values (?, ?, ?)",
            claimantId, "Test Claimant " + claimId, "test@example.com");
        jdbcTemplate.update(
            "insert into policy(id,coverage_limit,deductible,currency,effective_from,effective_to) values (?, ?, ?, 'USD', '2024-01-01', '2027-12-31')",
            policyId, new BigDecimal("1500"), new BigDecimal("250")
        );
        jdbcTemplate.update(
            "insert into claim(id,type,market,status,loss_date,reported_date,assigned_adjuster_id,reserve_amount,currency,version,claimant_id,policy_id) values (?, 'MOTOR', 'US', ?, '2025-06-15', '2026-10-15 09:00:00+00', ?, ?, 'USD', 1, ?, ?)",
            claimId, status.name(), adjuster.getId(), new BigDecimal(reserve), claimantId, policyId
        );
        if (new BigDecimal(paid).compareTo(BigDecimal.ZERO) > 0) {
            jdbcTemplate.update(
                "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) values (?, ?, ?, 'PAID', 'USD', '2026-11-01 10:00:00+00', '2026-11-02 10:00:00+00')",
                UUID.randomUUID(), claimId, new BigDecimal(paid)
            );
        }
        if (new BigDecimal(pending).compareTo(BigDecimal.ZERO) > 0) {
            jdbcTemplate.update(
                "insert into payment(id,claim_id,amount,status,currency,created_at,paid_at) values (?, ?, ?, 'PENDING', 'USD', '2026-11-10 10:00:00+00', NULL)",
                UUID.randomUUID(), claimId, new BigDecimal(pending)
            );
        }
        return new Fixture(claimId, adjuster);
    }

    private long countIdempotency() {
        return jdbcTemplate.queryForObject("select count(*) from idempotency_record", Long.class);
    }

    private void resetClaimRows() {
        jdbcTemplate.execute(
            "TRUNCATE TABLE idempotency_record, payment, claim_event, document, repairer_message, "
                + "outbox_message, claim, claimant, policy, adjuster RESTART IDENTITY CASCADE"
        );
        jdbcTemplate.update(
            "insert into adjuster(id,name) values (?, 'Alex Morgan'), (?, 'Jordan Lee'), (?, 'Samira Patel')",
            UUID.fromString("00000000-0000-4000-8000-000000000001"),
            UUID.fromString("00000000-0000-4000-8000-000000000002"),
            UUID.fromString("00000000-0000-4000-8000-000000000003")
        );
    }

    private record Fixture(UUID claimId, Adjuster adjuster) {
    }
}
