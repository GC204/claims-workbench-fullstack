package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.IdempotencyRecord;
import com.protectyou.claims.shared.IdempotencyRecordRepository;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.PaymentStatus;
import com.protectyou.claims.shared.exception.BadRequestException;
import com.protectyou.claims.shared.exception.DomainRuleException;
import com.protectyou.claims.shared.exception.ForbiddenException;
import com.protectyou.claims.shared.exception.IllegalTransitionException;
import com.protectyou.claims.shared.exception.NotFoundException;
import com.protectyou.claims.shared.exception.VersionConflictException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Service
public class ClaimStatusService {
    private final ClaimRepository claimRepository;
    private final PaymentRepository paymentRepository;
    private final ClaimEventRepository claimEventRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final ClaimStatusMachine statusMachine;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public ClaimStatusService(
        ClaimRepository claimRepository,
        PaymentRepository paymentRepository,
        ClaimEventRepository claimEventRepository,
        IdempotencyRecordRepository idempotencyRecordRepository,
        ObjectMapper objectMapper,
        JdbcTemplate jdbcTemplate
    ) {
        this.claimRepository = claimRepository;
        this.paymentRepository = paymentRepository;
        this.claimEventRepository = claimEventRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.statusMachine = new ClaimStatusMachine();
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ClaimDtos.ClaimStatusChange changeStatus(
        UUID claimId,
        String ifMatch,
        String idempotencyKey,
        Adjuster currentAdjuster,
        ClaimDtos.ClaimStatusChangeRequest request
    ) {
        long requestedVersion = parseIfMatch(ifMatch);
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required");
        }
        if (request == null || request.status() == null) {
            throw new BadRequestException("status is required");
        }

        String endpoint = "/claims/" + claimId + "/status";
        String requestHash = requestHash(request);
        IdempotencyRecord inFlight = new IdempotencyRecord(
            UUID.randomUUID(),
            currentAdjuster,
            idempotencyKey,
            endpoint,
            requestHash,
            0,
            Map.of("status", "in-progress"),
            OffsetDateTime.now()
        );
        idempotencyRecordRepository.saveAndFlush(inFlight);

        Claim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new NotFoundException("Claim not found"));
        if (claim.getAssignedAdjuster() == null
            || !claim.getAssignedAdjuster().getId().equals(currentAdjuster.getId())) {
            throw new ForbiddenException("The claim belongs to another adjuster");
        }
        if (claim.getVersion() != requestedVersion) {
            throw new VersionConflictException(claim.getVersion());
        }

        statusMachine.requireTransition(claim.getStatus(), request.status());

        if (request.status() == ClaimStatus.REJECTED
            && (request.note() == null || request.note().isBlank())) {
            throw new DomainRuleException("note is required when status is REJECTED");
        }

        boolean terminal = request.status() == ClaimStatus.CLOSED
            || request.status() == ClaimStatus.REJECTED;
        if (terminal && paymentRepository.existsByClaimIdAndStatus(claimId, PaymentStatus.PENDING)) {
            throw new DomainRuleException("pay or cancel pending payments first");
        }

        ClaimStatus from = claim.getStatus();
        ClaimStatus to = request.status();
        BigDecimal reserveReleased = BigDecimal.ZERO;

        if (to == ClaimStatus.CLOSED || to == ClaimStatus.REJECTED) {
            BigDecimal paid = paymentRepository.findByClaimId(claimId).stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.PAID)
                .map(payment -> payment.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
            reserveReleased = claim.getReserveAmount().subtract(paid).max(BigDecimal.ZERO);
            claim.setReserveAmount(paid);
        }
        claim.setStatus(to);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", from.name());
        payload.put("to", to.name());
        payload.put("actor_adjuster_id", currentAdjuster.getId().toString());
        payload.put("note", request.note());
        if (to == ClaimStatus.CLOSED || to == ClaimStatus.REJECTED) {
            payload.put("reserve_released", decimalString(reserveReleased));
        }

        ClaimEvent event = new ClaimEvent(
            UUID.randomUUID(),
            claim,
            "CLAIM_STATUS_CHANGED",
            payload,
            OffsetDateTime.now(),
            currentAdjuster
        );
        claimEventRepository.save(event);
        if (to == ClaimStatus.CLOSED || to == ClaimStatus.REJECTED) {
            Map<String, Object> reservePayload = new LinkedHashMap<>();
            reservePayload.put("from", from.name());
            reservePayload.put("to", to.name());
            reservePayload.put("actor_adjuster_id", currentAdjuster.getId().toString());
            reservePayload.put("reserve_released", decimalString(reserveReleased));
            reservePayload.put("currency", claim.getCurrency());
            claimEventRepository.save(new ClaimEvent(
                UUID.randomUUID(),
                claim,
                "RESERVE_RELEASED",
                reservePayload,
                OffsetDateTime.now(),
                currentAdjuster
            ));
        }

        try {
            claimRepository.saveAndFlush(claim);
        } catch (ObjectOptimisticLockingFailureException exception) {
            Long currentVersion = jdbcTemplate.queryForObject(
                "select version from claim where id = ?",
                Long.class,
                claimId
            );
            throw new VersionConflictException(currentVersion);
        }

        List<ClaimStatus> allowed = statusMachine.allowedTransitions(claim.getStatus());
        ClaimDtos.ClaimStatusChange response = new ClaimDtos.ClaimStatusChange(
            claim.getId(),
            claim.getStatus(),
            claim.getVersion(),
            allowed
        );

        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("id", claim.getId().toString());
        responseBody.put("status", claim.getStatus().name());
        responseBody.put("version", claim.getVersion());
        responseBody.put(
            "allowed_next_statuses",
            allowed.stream().map(Enum::name).toList()
        );
        inFlight.complete(200, responseBody);
        idempotencyRecordRepository.save(inFlight);

        return response;
    }

    public ClaimDtos.ClaimStatusChange replay(IdempotencyRecord record) {
        Map<String, Object> body = record.getResponseBody();
        return new ClaimDtos.ClaimStatusChange(
            UUID.fromString(body.get("id").toString()),
            ClaimStatus.valueOf(body.get("status").toString()),
            ((Number) body.get("version")).longValue(),
            ((List<?>) body.get("allowed_next_statuses")).stream()
                .map(Object::toString)
                .map(ClaimStatus::valueOf)
                .toList()
        );
    }

    private String decimalString(BigDecimal value) {
        BigDecimal normalized = value.stripTrailingZeros();
        return normalized.scale() < 0
            ? normalized.setScale(0).toPlainString()
            : normalized.toPlainString();
    }

    private long parseIfMatch(String ifMatch) {
        if (ifMatch == null || !ifMatch.matches("^\"[0-9]+\"$")) {
            throw new BadRequestException("If-Match must be a quoted integer claim version");
        }
        return Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1));
    }

    private String requestHash(ClaimDtos.ClaimStatusChangeRequest request) {
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                "status", request.status().name(),
                "note", request.note() == null ? "" : request.note()
            ));
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                digest.digest(json.getBytes(StandardCharsets.UTF_8))
            );
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                "Unable to hash idempotency request",
                exception
            );
        }
    }

}
