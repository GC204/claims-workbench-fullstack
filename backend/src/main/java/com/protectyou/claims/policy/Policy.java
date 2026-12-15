package com.protectyou.claims.policy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "policy")
public class Policy {
    @Id
    private UUID id;
    @Column(name = "coverage_limit", precision = 19, scale = 4)
    private BigDecimal coverageLimit;
    @Column(precision = 19, scale = 4)
    private BigDecimal deductible;
    private String currency;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;

    protected Policy() {
    }

    public UUID getId() {
        return id;
    }

    public BigDecimal getCoverageLimit() {
        return coverageLimit;
    }

    public BigDecimal getDeductible() {
        return deductible;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
    }
}
