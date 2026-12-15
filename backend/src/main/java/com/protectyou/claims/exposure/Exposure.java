package com.protectyou.claims.exposure;

import java.math.BigDecimal;

public record Exposure(
    BigDecimal paid,
    BigDecimal outstandingReserve,
    BigDecimal committed,
    BigDecimal coverageLimit,
    BigDecimal policyHeadroom,
    boolean breach
) {
}
