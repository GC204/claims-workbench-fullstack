package com.protectyou.claims.claims;

import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.ClaimType;

public record CaseloadQuery(
    String market,
    ClaimStatus status,
    ClaimType type,
    String currency,
    String flag,
    String sort,
    int page,
    int size
) {
}
