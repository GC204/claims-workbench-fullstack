package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.CurrentAdjusterResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class ClaimController {
    private final CurrentAdjusterResolver currentAdjusterResolver;
    private final ClaimStatusFacade claimStatusFacade;
    private final ClaimQueryService claimQueryService;

    public ClaimController(
        CurrentAdjusterResolver currentAdjusterResolver,
        ClaimStatusFacade claimStatusFacade,
        ClaimQueryService claimQueryService
    ) {
        this.currentAdjusterResolver = currentAdjusterResolver;
        this.claimStatusFacade = claimStatusFacade;
        this.claimQueryService = claimQueryService;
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
