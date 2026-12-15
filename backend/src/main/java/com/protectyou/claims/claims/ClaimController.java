package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.CurrentAdjusterResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.UUID;

@RestController
public class ClaimController {
    private final CurrentAdjusterResolver currentAdjusterResolver;
    private final ClaimStatusFacade claimStatusFacade;
    private final ClaimQueryService claimQueryService;
    private final CaseloadService caseloadService;
    private final ClaimFinancialsFacade claimFinancialsFacade;
    private final ClaimFinancialsService claimFinancialsService;

    public ClaimController(
        CurrentAdjusterResolver currentAdjusterResolver,
        ClaimStatusFacade claimStatusFacade,
        ClaimQueryService claimQueryService,
        CaseloadService caseloadService,
        ClaimFinancialsFacade claimFinancialsFacade,
        ClaimFinancialsService claimFinancialsService
    ) {
        this.currentAdjusterResolver = currentAdjusterResolver;
        this.claimStatusFacade = claimStatusFacade;
        this.claimQueryService = claimQueryService;
        this.caseloadService = caseloadService;
        this.claimFinancialsFacade = claimFinancialsFacade;
        this.claimFinancialsService = claimFinancialsService;
    }

    @GetMapping("/api/v1/adjusters/me/caseload")
    public ResponseEntity<CaseloadDtos.CaseloadPage> getCaseload(
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String market,
        @RequestParam(required = false) String type,
        @RequestParam(required = false) String currency,
        @RequestParam(required = false) String flag,
        @RequestParam(required = false) String sort,
        @RequestParam(required = false) Integer page,
        @RequestParam(required = false) Integer size,
        HttpServletRequest request
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(request);
        CaseloadService.CaseloadSnapshot snapshot = caseloadService.getCaseloadSnapshot(
            currentAdjuster,
            status,
            market,
            type,
            currency,
            flag,
            sort,
            page,
            size
        );
        String etag = snapshot.etag();
        if (ifNoneMatchMatches(request, etag)) {
            return ResponseEntity.status(304)
                .header("ETag", etag)
                .header("Vary", "X-Adjuster-Id")
                .build();
        }
        return ResponseEntity.ok()
            .header("ETag", etag)
            .header("Vary", "X-Adjuster-Id")
            .body(snapshot.page());
    }

    private boolean ifNoneMatchMatches(HttpServletRequest request, String etag) {
        Enumeration<String> headerValues = request.getHeaders("If-None-Match");
        while (headerValues.hasMoreElements()) {
            for (String candidate : parseEntityTags(headerValues.nextElement())) {
                if ("*".equals(candidate) || weaklyEquals(candidate, etag)) {
                    return true;
                }
            }
        }
        return false;
    }

    private List<String> parseEntityTags(String headerValue) {
        List<String> entityTags = new ArrayList<>();
        int tokenStart = 0;
        boolean insideQuotes = false;
        for (int i = 0; i < headerValue.length(); i++) {
            char current = headerValue.charAt(i);
            if (current == '"') {
                insideQuotes = !insideQuotes;
            } else if (current == ',' && !insideQuotes) {
                addEntityTag(entityTags, headerValue.substring(tokenStart, i));
                tokenStart = i + 1;
            }
        }
        addEntityTag(entityTags, headerValue.substring(tokenStart));
        return entityTags;
    }

    private void addEntityTag(List<String> entityTags, String candidate) {
        String trimmed = candidate.trim();
        if (!trimmed.isEmpty()) {
            entityTags.add(trimmed);
        }
    }

    private boolean weaklyEquals(String candidate, String etag) {
        String normalized = candidate.startsWith("W/")
            ? candidate.substring(2).trim()
            : candidate;
        return normalized.equals(etag);
    }

    @GetMapping("/api/v1/claims/{id}")
    public ResponseEntity<ClaimDtos.ClaimDetailDto> getClaim(
        @PathVariable UUID id,
        HttpServletRequest request
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(request);
        ClaimDtos.ClaimDetailDto detail = claimQueryService.getClaim(id, currentAdjuster);
        long version = detail.claim().version();
        return ResponseEntity.ok()
            .header("ETag", "\"" + version + "\"")
            .body(detail);
    }

    @PostMapping("/api/v1/claims/{id}/status")
    public ResponseEntity<ClaimDtos.ClaimStatusChange> changeStatus(
        @PathVariable UUID id,
        @RequestHeader(value = "If-Match", required = false) String ifMatch,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @RequestBody ClaimDtos.ClaimStatusChangeRequest request,
        HttpServletRequest httpRequest
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(httpRequest);
        ClaimDtos.ClaimStatusChange response = claimStatusFacade.changeStatus(
            id,
            ifMatch,
            idempotencyKey,
            currentAdjuster,
            request
        );
        return ResponseEntity.ok()
            .header("ETag", "\"" + response.version() + "\"")
            .body(response);
    }

    @PutMapping("/api/v1/claims/{id}/reserve")
    public ResponseEntity<ClaimDtos.ClaimFinancialsDto> updateReserve(
        @PathVariable UUID id,
        @RequestHeader(value = "If-Match", required = false) String ifMatch,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @RequestBody ClaimDtos.ReserveUpdateRequest request,
        HttpServletRequest httpRequest
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(httpRequest);
        ClaimDtos.ClaimWriteResult<ClaimDtos.ClaimFinancialsDto> result =
            claimFinancialsFacade.updateReserve(
                id,
                ifMatch,
                idempotencyKey,
                currentAdjuster,
                request
            );
        return ResponseEntity.status(result.responseStatus())
            .header("ETag", "\"" + result.claimVersion() + "\"")
            .body(result.body());
    }

    @PostMapping("/api/v1/claims/{id}/payments")
    public ResponseEntity<ClaimDtos.PaymentDto> createPayment(
        @PathVariable UUID id,
        @RequestHeader(value = "If-Match", required = false) String ifMatch,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @RequestBody ClaimDtos.PaymentCreateRequest request,
        HttpServletRequest httpRequest
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(httpRequest);
        ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> result =
            claimFinancialsFacade.createPayment(
                id,
                ifMatch,
                idempotencyKey,
                currentAdjuster,
                request
            );
        return ResponseEntity.status(result.responseStatus())
            .header("ETag", "\"" + result.claimVersion() + "\"")
            .body(result.body());
    }

    @GetMapping("/api/v1/claims/{id}/payments")
    public ResponseEntity<java.util.List<ClaimDtos.PaymentDto>> getPayments(
        @PathVariable UUID id,
        HttpServletRequest httpRequest
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(httpRequest);
        return ResponseEntity.ok(claimFinancialsService.getPayments(id, currentAdjuster));
    }

    @PostMapping("/api/v1/claims/{id}/payments/{paymentId}/status")
    public ResponseEntity<ClaimDtos.PaymentDto> updatePaymentStatus(
        @PathVariable UUID id,
        @PathVariable UUID paymentId,
        @RequestHeader(value = "If-Match", required = false) String ifMatch,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @RequestBody ClaimDtos.PaymentStatusChangeRequest request,
        HttpServletRequest httpRequest
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(httpRequest);
        ClaimDtos.ClaimWriteResult<ClaimDtos.PaymentDto> result =
            claimFinancialsFacade.updatePaymentStatus(
                id,
                paymentId,
                ifMatch,
                idempotencyKey,
                currentAdjuster,
                request
            );
        return ResponseEntity.status(result.responseStatus())
            .header("ETag", "\"" + result.claimVersion() + "\"")
            .body(result.body());
    }

    @GetMapping("/api/v1/claims/{id}/events")
    public ResponseEntity<ClaimDtos.ClaimEventPage> getEvents(
        @PathVariable UUID id,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        HttpServletRequest request
    ) {
        Adjuster currentAdjuster = currentAdjusterResolver.resolve(request);
        return ResponseEntity.ok(claimQueryService.getEvents(id, currentAdjuster, page, size));
    }
}
