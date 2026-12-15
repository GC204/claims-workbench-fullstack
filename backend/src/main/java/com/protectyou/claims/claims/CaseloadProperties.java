package com.protectyou.claims.claims;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "claims.caseload.sla")
public record CaseloadProperties(
    int reportedAgedDays,
    int awaitingRepairerAgedDays
) {
}
