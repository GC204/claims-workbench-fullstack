package com.protectyou.claims.claims;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.ClaimType;

import java.util.List;
import java.util.UUID;

public final class CaseloadDtos {
    private CaseloadDtos() {
    }

    public record SlaFlags(
        @JsonProperty("days_since_reported") int daysSinceReported,
        @JsonProperty("awaiting_repairer_age") int awaitingRepairerAge,
        @JsonProperty("exposure_breach") boolean exposureBreach
    ) {
    }

    public record Exposure(
        String paid,
        @JsonProperty("outstanding_reserve") String outstandingReserve,
        String committed,
        @JsonProperty("coverage_limit") String coverageLimit,
        @JsonProperty("policy_headroom") String policyHeadroom,
        boolean breach
    ) {
    }

    public record CaseloadItem(
        UUID id,
        ClaimType type,
        String market,
        ClaimStatus status,
        @JsonProperty("reported_date") String reportedDate,
        @JsonProperty("claimant_name") String claimantName,
        @JsonProperty("reserve_amount") String reserveAmount,
        String currency,
        @JsonProperty("sla") SlaFlags sla,
        Exposure exposure,
        long version
    ) {
    }

    public record CurrencyTotal(
        String currency,
        @JsonProperty("outstanding_reserve") String outstandingReserve,
        String committed,
        String paid,
        @JsonProperty("breach_count") int breachCount
    ) {
    }

    public record PageMetadata(
        int page,
        int size,
        @JsonProperty("total_elements") long totalElements,
        @JsonProperty("total_pages") int totalPages
    ) {
    }

    public record CaseloadPage(
        List<CaseloadItem> items,
        @JsonProperty("per_currency_totals") List<CurrencyTotal> perCurrencyTotals,
        PageMetadata page
    ) {
    }
}
