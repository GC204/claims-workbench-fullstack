package com.protectyou.claims.claims;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.ClaimType;
import com.protectyou.claims.shared.enums.PaymentStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ClaimDtos {
    private ClaimDtos() {
    }

    public record ClaimStatusChangeRequest(ClaimStatus status, String note) {
    }

    public record ClaimStatusChange(
        UUID id,
        ClaimStatus status,
        long version,
        @JsonProperty("allowed_next_statuses") List<ClaimStatus> allowedNextStatuses
    ) {
    }

    public record AdjusterDto(UUID id, String name) {
    }

    public record ClaimantDto(UUID id, String name, String contact) {
    }

    public record PolicyDto(
        UUID id,
        String coverageLimit,
        String deductible,
        String currency,
        String effectiveFrom,
        String effectiveTo
    ) {
    }

    public record ClaimDto(
        UUID id,
        ClaimType type,
        String market,
        ClaimStatus status,
        String lossDate,
        OffsetDateTime reportedDate,
        @JsonInclude(JsonInclude.Include.NON_NULL) AdjusterDto assignedAdjuster,
        String reserveAmount,
        String currency,
        long version
    ) {
    }

    public record ExposureDto(
        String paid,
        @JsonProperty("outstanding_reserve")
        String outstandingReserve,
        String committed,
        @JsonProperty("coverage_limit")
        String coverageLimit,
        @JsonProperty("policy_headroom")
        String policyHeadroom,
        boolean breach
    ) {
    }

    public record ClaimFinancialsDto(
        @JsonUnwrapped ExposureDto exposure,
        @JsonProperty("reserve_amount")
        String reserveAmount,
        String currency,
        long version
    ) {
    }

    public record ClaimDetailDto(
        ClaimDto claim,
        ClaimantDto claimant,
        PolicyDto policy,
        ClaimFinancialsDto financials,
        @JsonProperty("allowed_next_statuses") List<ClaimStatus> allowedNextStatuses
    ) {
    }

    public record ClaimEventDto(
        UUID id,
        @JsonProperty("claim_id") UUID claimId,
        @JsonProperty("event_type") String eventType,
        Map<String, Object> payload,
        @JsonProperty("occurred_at") OffsetDateTime occurredAt,
        @JsonProperty("actor_adjuster_id") UUID actorAdjusterId
    ) {
    }

    public record ClaimEventPage(
        List<ClaimEventDto> items,
        PageMetadata page
    ) {
    }

    public record ReserveUpdateRequest(
        @JsonProperty("reserve_amount") String reserveAmount
    ) {
    }

    public record PaymentCreateRequest(String amount, String currency) {
    }

    public enum PaymentTargetStatus {
        PAID,
        CANCELLED
    }

    public record PaymentStatusChangeRequest(PaymentTargetStatus status) {
    }

    public record PaymentDto(
        java.util.UUID id,
        @JsonProperty("claim_id") java.util.UUID claimId,
        String amount,
        String currency,
        PaymentStatus status,
        @JsonProperty("created_at") OffsetDateTime createdAt,
        @JsonProperty("paid_at") OffsetDateTime paidAt
    ) {
    }

    public record ClaimWriteResult<T>(
        int responseStatus,
        T body,
        long claimVersion
    ) {
    }

    public record PageMetadata(
        int page,
        int size,
        @JsonProperty("total_elements") long totalElements,
        @JsonProperty("total_pages") int totalPages
    ) {
    }
}
