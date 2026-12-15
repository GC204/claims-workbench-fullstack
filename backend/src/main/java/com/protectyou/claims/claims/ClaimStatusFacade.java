package com.protectyou.claims.claims;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.IdempotencyRecord;
import com.protectyou.claims.shared.IdempotencyRecordRepository;
import com.protectyou.claims.shared.exception.DomainRuleException;
import com.protectyou.claims.shared.exception.BadRequestException;
import com.protectyou.claims.shared.exception.ConcurrentIdempotencyException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
@Service
public class ClaimStatusFacade {
    private final ClaimStatusService statusService;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final ObjectMapper objectMapper;

    public ClaimStatusFacade(
        ClaimStatusService statusService,
        IdempotencyRecordRepository idempotencyRecordRepository,
        ObjectMapper objectMapper
    ) {
        this.statusService = statusService;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.objectMapper = objectMapper;
    }

    public ClaimDtos.ClaimStatusChange changeStatus(
        UUID claimId,
        String ifMatch,
        String idempotencyKey,
        Adjuster currentAdjuster,
        ClaimDtos.ClaimStatusChangeRequest request
    ) {
        if (ifMatch == null || !ifMatch.matches("^\"[0-9]+\"$")) {
            throw new BadRequestException(
                "If-Match must be a quoted integer claim version"
            );
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required");
        }
        String endpoint = "/claims/" + claimId + "/status";
        String requestHash = requestHash(request);
        var existing = idempotencyRecordRepository.findByAdjusterIdAndKeyAndEndpoint(
            currentAdjuster.getId(),
            idempotencyKey,
            endpoint
        );
        if (existing.isPresent()) {
            return resolveExisting(existing.get(), requestHash);
        }

        try {
            return statusService.changeStatus(
                claimId,
                ifMatch,
                idempotencyKey,
                currentAdjuster,
                request
            );
        } catch (DataIntegrityViolationException exception) {
            var committed = idempotencyRecordRepository
                .findByAdjusterIdAndKeyAndEndpoint(
                    currentAdjuster.getId(),
                    idempotencyKey,
                    endpoint
                );
            if (committed.isEmpty()) {
                throw new ConcurrentIdempotencyException();
            }
            return resolveExisting(committed.get(), requestHash);
        }
    }

    private ClaimDtos.ClaimStatusChange resolveExisting(
        IdempotencyRecord record,
        String requestHash
    ) {
        if (!record.getRequestHash().equals(requestHash)) {
            throw new DomainRuleException("Idempotency-Key reuse with a different body");
        }
        return statusService.replay(record);
    }

    private String requestHash(ClaimDtos.ClaimStatusChangeRequest request) {
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                "status", request.status().name(),
                "note", request.note() == null ? "" : request.note()
            ));
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(json.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Unable to hash idempotency request", exception);
        }
    }
}
