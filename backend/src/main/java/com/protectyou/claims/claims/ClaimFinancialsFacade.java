package com.protectyou.claims.claims;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.IdempotencyRecord;
import com.protectyou.claims.shared.IdempotencyRecordRepository;
import com.protectyou.claims.shared.exception.BadRequestException;
import com.protectyou.claims.shared.exception.ConcurrentIdempotencyException;
import com.protectyou.claims.shared.exception.DomainRuleException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

@Service
public class ClaimFinancialsFacade {
    private final ClaimFinancialsService financialsService;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final ObjectMapper objectMapper;

    public ClaimFinancialsFacade(
        ClaimFinancialsService financialsService,
        IdempotencyRecordRepository idempotencyRecordRepository,
        ObjectMapper objectMapper
    ) {
        this.financialsService = financialsService;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.objectMapper = objectMapper;
    }

    public ClaimDtos.ClaimWriteResult<ClaimDtos.ClaimFinancialsDto> updateReserve(
        UUID claimId,
        String ifMatch,
        String idempotencyKey,
        Adjuster actor,
        ClaimDtos.ReserveUpdateRequest request
    ) {
        String endpoint = "/claims/" + claimId + "/reserve";
        return execute(
            endpoint,
            ifMatch,
            idempotencyKey,
            actor,
            request,
            ClaimDtos.ClaimFinancialsDto.class,
            hash -> financialsService.updateReserve(
                claimId, ifMatch, idempotencyKey, hash, actor, request
            )
        );
    }

    public ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> createPayment(
        UUID claimId,
        String ifMatch,
        String idempotencyKey,
        Adjuster actor,
        ClaimDtos.PaymentCreateRequest request
    ) {
        String endpoint = "/claims/" + claimId + "/payments";
        return execute(
            endpoint,
            ifMatch,
            idempotencyKey,
            actor,
            request,
            ClaimDtos.PaymentDto.class,
            hash -> financialsService.createPayment(
                claimId, ifMatch, idempotencyKey, hash, actor, request
            )
        );
    }

    public ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> updatePaymentStatus(
        UUID claimId,
        UUID paymentId,
        String ifMatch,
        String idempotencyKey,
        Adjuster actor,
        ClaimDtos.PaymentStatusChangeRequest request
    ) {
        String endpoint = "/claims/" + claimId + "/payments/" + paymentId + "/status";
        return execute(
            endpoint,
            ifMatch,
            idempotencyKey,
            actor,
            request,
            ClaimDtos.PaymentDto.class,
            hash -> financialsService.updatePaymentStatus(
                claimId, paymentId, ifMatch, idempotencyKey, hash, actor, request
            )
        );
    }

    private <T> ClaimDtos.ClaimWriteResult<T> execute(
        String endpoint,
        String ifMatch,
        String idempotencyKey,
        Adjuster actor,
        Object request,
        Class<T> responseType,
        Function<String, ClaimDtos.ClaimWriteResult<T>> write
    ) {
        validateHeaders(ifMatch, idempotencyKey);
        if (request == null) {
            throw new BadRequestException("Request body is required");
        }
        String requestHash = requestHash(request);
        var existing = idempotencyRecordRepository.findByAdjusterIdAndKeyAndEndpoint(
            actor.getId(),
            idempotencyKey,
            endpoint
        );
        if (existing.isPresent()) {
            return resolveExisting(existing.get(), requestHash, responseType);
        }

        try {
            return write.apply(requestHash);
        } catch (DataIntegrityViolationException exception) {
            var committed = idempotencyRecordRepository.findByAdjusterIdAndKeyAndEndpoint(
                actor.getId(),
                idempotencyKey,
                endpoint
            );
            if (committed.isEmpty()) {
                throw new ConcurrentIdempotencyException();
            }
            return resolveExisting(committed.get(), requestHash, responseType);
        }
    }

    private void validateHeaders(String ifMatch, String idempotencyKey) {
        if (ifMatch == null || !ifMatch.matches("^\"[0-9]+\"$")) {
            throw new BadRequestException(
                "If-Match must be a quoted integer claim version"
            );
        }
        try {
            Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1));
        } catch (NumberFormatException exception) {
            throw new BadRequestException("If-Match version is outside the supported range");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new BadRequestException("Idempotency-Key must contain 1 to 128 characters");
        }
    }

    private <T> ClaimDtos.ClaimWriteResult<T> resolveExisting(
        IdempotencyRecord record,
        String requestHash,
        Class<T> responseType
    ) {
        if (!record.getRequestHash().equals(requestHash)) {
            throw new DomainRuleException("Idempotency-Key reuse with a different body");
        }
        if (record.getResponseStatus() < 200) {
            throw new ConcurrentIdempotencyException();
        }
        Map<String, Object> stored = record.getResponseBody();
        Object responseBody = stored.get("body");
        Object versionValue = stored.get("claim_version");
        if (!(versionValue instanceof Number version)) {
            throw new IllegalStateException("Stored idempotency response has no claim version");
        }
        return new ClaimDtos.ClaimWriteResult<>(
            record.getResponseStatus(),
            objectMapper.convertValue(responseBody, responseType),
            version.longValue()
        );
    }

    private String requestHash(Object request) {
        try {
            byte[] body = objectMapper.writeValueAsString(request).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Unable to hash financial idempotency request", exception);
        }
    }
}
