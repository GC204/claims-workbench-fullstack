package com.protectyou.claims.claims;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.IdempotencyRecord;
import com.protectyou.claims.shared.IdempotencyRecordRepository;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.PaymentStatus;
import com.protectyou.claims.shared.exception.BadRequestException;
import com.protectyou.claims.shared.exception.DomainRuleException;
import com.protectyou.claims.shared.exception.ForbiddenException;
import com.protectyou.claims.shared.exception.NotFoundException;
import com.protectyou.claims.shared.exception.PaymentConflictException;
import com.protectyou.claims.shared.exception.VersionConflictException;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ClaimFinancialsService {
    private final ClaimRepository claimRepository;
    private final PaymentRepository paymentRepository;
    private final ClaimEventRepository claimEventRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final ClaimFinancialsMapper financialsMapper;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public ClaimFinancialsService(
        ClaimRepository claimRepository,
        PaymentRepository paymentRepository,
        ClaimEventRepository claimEventRepository,
        IdempotencyRecordRepository idempotencyRecordRepository,
        ClaimFinancialsMapper financialsMapper,
        EntityManager entityManager,
        JdbcTemplate jdbcTemplate,
        ObjectMapper objectMapper
    ) {
        this.claimRepository = claimRepository;
        this.paymentRepository = paymentRepository;
        this.claimEventRepository = claimEventRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.financialsMapper = financialsMapper;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ClaimDtos.ClaimWriteResult<ClaimDtos.ClaimFinancialsDto> updateReserve(
        UUID claimId,
        String ifMatch,
        String idempotencyKey,
        String requestHash,
        Adjuster actor,
        ClaimDtos.ReserveUpdateRequest request
    ) {
        long expectedVersion = parseIfMatch(ifMatch);
        IdempotencyRecord record = register(
            actor,
            idempotencyKey,
            "/claims/" + claimId + "/reserve",
            requestHash
        );
        Claim claim = loadWritableClaim(claimId, expectedVersion, actor);
        BigDecimal reserve = parseAmount(request == null ? null : request.reserveAmount(), "reserve_amount");
        if (reserve.compareTo(totalObligations(claimId)) < 0) {
            throw new DomainRuleException("reserve_amount must be greater than or equal to paid plus pending");
        }

        BigDecimal previousReserve = claim.getReserveAmount();
        Map<String, Object> payload = eventPayload(actor, claim.getCurrency());
        payload.put("previous_reserve_amount", decimalString(previousReserve));
        payload.put("reserve_amount", decimalString(reserve));
        appendEvent(claim, actor, "RESERVE_UPDATED", payload);

        if (claimRepository.updateReserveAndIncrementVersion(
            claimId,
            expectedVersion,
            reserve
        ) != 1) {
            throw new VersionConflictException(currentVersion(claimId));
        }
        entityManager.refresh(claim);

        ClaimDtos.ClaimFinancialsDto body = financialsMapper.map(
            claim,
            paymentRepository.findByClaimId(claimId)
        );
        ClaimDtos.ClaimWriteResult<ClaimDtos.ClaimFinancialsDto> result =
            new ClaimDtos.ClaimWriteResult<>(200, body, claim.getVersion());
        complete(record, result);
        return result;
    }

    @Transactional
    public ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> createPayment(
        UUID claimId,
        String ifMatch,
        String idempotencyKey,
        String requestHash,
        Adjuster actor,
        ClaimDtos.PaymentCreateRequest request
    ) {
        long expectedVersion = parseIfMatch(ifMatch);
        IdempotencyRecord record = register(
            actor,
            idempotencyKey,
            "/claims/" + claimId + "/payments",
            requestHash
        );
        Claim claim = loadWritableClaim(claimId, expectedVersion, actor);
        if (request == null) {
            throw new BadRequestException("Payment request is required");
        }

        BigDecimal amount = parseAmount(request.amount(), "amount");
        if (amount.signum() <= 0) {
            throw new DomainRuleException("Payment amount must be greater than zero");
        }
        validateCurrency(request.currency());
        if (!claim.getCurrency().equals(request.currency())) {
            throw new DomainRuleException("Payment currency must match claim currency");
        }
        if (totalObligations(claimId).add(amount).compareTo(claim.getReserveAmount()) > 0) {
            throw new DomainRuleException("paid plus pending plus payment amount must not exceed reserve_amount");
        }

        OffsetDateTime createdAt = OffsetDateTime.now();
        Payment payment = new Payment(
            UUID.randomUUID(),
            claim,
            amount,
            PaymentStatus.PENDING,
            claim.getCurrency(),
            createdAt,
            null
        );
        paymentRepository.saveAndFlush(payment);

        Map<String, Object> payload = eventPayload(actor, claim.getCurrency());
        payload.put("payment_id", payment.getId().toString());
        payload.put("amount", decimalString(amount));
        payload.put("status", PaymentStatus.PENDING.name());
        appendEvent(claim, actor, "PAYMENT_CREATED", payload);

        incrementVersion(claim);
        ClaimDtos.PaymentDto body = financialsMapper.map(payment);
        ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> result =
            new ClaimDtos.ClaimWriteResult<>(201, body, claim.getVersion());
        complete(record, result);
        return result;
    }

    @Transactional
    public ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> updatePaymentStatus(
        UUID claimId,
        UUID paymentId,
        String ifMatch,
        String idempotencyKey,
        String requestHash,
        Adjuster actor,
        ClaimDtos.PaymentStatusChangeRequest request
    ) {
        long expectedVersion = parseIfMatch(ifMatch);
        IdempotencyRecord record = register(
            actor,
            idempotencyKey,
            "/claims/" + claimId + "/payments/" + paymentId + "/status",
            requestHash
        );
        Claim claim = loadWritableClaim(claimId, expectedVersion, actor);
        if (request == null || request.status() == null) {
            throw new BadRequestException("Payment status is required");
        }
        Payment payment = paymentRepository.findByIdAndClaimId(paymentId, claimId)
            .orElseThrow(() -> new NotFoundException("Payment not found"));
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new PaymentConflictException("Only PENDING payments can change status");
        }

        PaymentStatus nextStatus = PaymentStatus.valueOf(request.status().name());
        OffsetDateTime paidAt = nextStatus == PaymentStatus.PAID
            ? OffsetDateTime.now()
            : null;
        payment.changeStatus(nextStatus, paidAt);
        paymentRepository.saveAndFlush(payment);

        if (totalObligations(claimId).compareTo(claim.getReserveAmount()) > 0) {
            throw new DomainRuleException("paid plus pending must not exceed reserve_amount");
        }
        Map<String, Object> payload = eventPayload(actor, claim.getCurrency());
        payload.put("payment_id", payment.getId().toString());
        payload.put("from", PaymentStatus.PENDING.name());
        payload.put("to", nextStatus.name());
        payload.put("amount", decimalString(payment.getAmount()));
        appendEvent(claim, actor, "PAYMENT_STATUS_CHANGED", payload);

        incrementVersion(claim);
        ClaimDtos.PaymentDto body = financialsMapper.map(payment);
        ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> result =
            new ClaimDtos.ClaimWriteResult<>(200, body, claim.getVersion());
        complete(record, result);
        return result;
    }

    @Transactional(readOnly = true)
    public List<ClaimDtos.PaymentDto> getPayments(UUID claimId, Adjuster actor) {
        Claim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new NotFoundException("Claim not found"));
        requireOwner(claim, actor);
        return financialsMapper.mapPayments(
            paymentRepository.findByClaimIdOrderByCreatedAtAscIdAsc(claimId)
        );
    }

    private Claim loadWritableClaim(UUID claimId, long expectedVersion, Adjuster actor) {
        Claim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new NotFoundException("Claim not found"));
        requireOwner(claim, actor);
        if (claim.getVersion() != expectedVersion) {
            throw new VersionConflictException(claim.getVersion());
        }
        if (claim.getStatus() == ClaimStatus.CLOSED || claim.getStatus() == ClaimStatus.REJECTED) {
            throw new DomainRuleException("Financial changes are not allowed for CLOSED or REJECTED claims");
        }
        return claim;
    }

    private void requireOwner(Claim claim, Adjuster actor) {
        if (claim.getAssignedAdjuster() == null
            || !claim.getAssignedAdjuster().getId().equals(actor.getId())) {
            throw new ForbiddenException("The claim belongs to another adjuster");
        }
    }

    private IdempotencyRecord register(
        Adjuster actor,
        String key,
        String endpoint,
        String requestHash
    ) {
        if (key == null || key.isBlank() || key.length() > 128) {
            throw new BadRequestException("Idempotency-Key must contain 1 to 128 characters");
        }
        IdempotencyRecord record = new IdempotencyRecord(
            UUID.randomUUID(),
            actor,
            key,
            endpoint,
            requestHash,
            0,
            Map.of("state", "IN_PROGRESS"),
            OffsetDateTime.now()
        );
        return idempotencyRecordRepository.saveAndFlush(record);
    }

    private void appendEvent(
        Claim claim,
        Adjuster actor,
        String eventType,
        Map<String, Object> payload
    ) {
        claimEventRepository.saveAndFlush(new ClaimEvent(
            UUID.randomUUID(),
            claim,
            eventType,
            payload,
            OffsetDateTime.now(),
            actor
        ));
    }

    private void incrementVersion(Claim claim) {
        if (claimRepository.incrementVersionIfCurrent(claim.getId(), claim.getVersion()) != 1) {
            throw new VersionConflictException(currentVersion(claim.getId()));
        }
        entityManager.refresh(claim);
    }

    private long currentVersion(UUID claimId) {
        Long version = jdbcTemplate.queryForObject(
            "select version from claim where id = ?",
            Long.class,
            claimId
        );
        if (version == null) {
            throw new NotFoundException("Claim not found");
        }
        return version;
    }

    private BigDecimal totalObligations(UUID claimId) {
        return paymentRepository.findByClaimId(claimId).stream()
            .filter(payment -> payment.getStatus() == PaymentStatus.PAID
                || payment.getStatus() == PaymentStatus.PENDING)
            .map(Payment::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private long parseIfMatch(String ifMatch) {
        if (ifMatch == null || !ifMatch.matches("^\"[0-9]+\"$")) {
            throw new BadRequestException("If-Match must be a quoted integer claim version");
        }
        try {
            return Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1));
        } catch (NumberFormatException exception) {
            throw new BadRequestException("If-Match version is outside the supported range");
        }
    }

    private BigDecimal parseAmount(String amount, String field) {
        if (amount == null || !amount.matches("^\\d+(\\.\\d{1,4})?$")) {
            throw new BadRequestException(field + " must be a decimal string with at most 4 places");
        }
        BigDecimal value = new BigDecimal(amount);
        if (value.precision() > 19) {
            throw new DomainRuleException(field + " exceeds the supported monetary precision");
        }
        return value;
    }

    private void validateCurrency(String currency) {
        if (currency == null || !currency.matches("^[A-Z]{3}$")) {
            throw new BadRequestException("currency must be an ISO-4217 code");
        }
        try {
            Currency.getInstance(currency);
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("currency must be an ISO-4217 code");
        }
    }

    private Map<String, Object> eventPayload(Adjuster actor, String currency) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("actor_adjuster_id", actor.getId().toString());
        payload.put("currency", currency);
        return payload;
    }

    private String decimalString(BigDecimal value) {
        BigDecimal normalized = value.stripTrailingZeros();
        return normalized.scale() < 0
            ? normalized.setScale(0).toPlainString()
            : normalized.toPlainString();
    }

    private <T> void complete(IdempotencyRecord record, ClaimDtos.ClaimWriteResult<T> result) {
        Map<String, Object> body = objectMapper.convertValue(
            result.body(),
            new TypeReference<Map<String, Object>>() { }
        );
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("body", body);
        response.put("claim_version", result.claimVersion());
        record.complete(result.responseStatus(), response);
    }
}
