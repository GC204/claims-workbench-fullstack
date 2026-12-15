package com.protectyou.claims.claims;

import com.protectyou.claims.shared.enums.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "payment")
public class Payment {
    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "claim_id")
    private Claim claim;
    @Column(precision = 19, scale = 4)
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private String currency;
    private OffsetDateTime createdAt;
    private OffsetDateTime paidAt;

    protected Payment() {
    }

    public Payment(
        UUID id,
        Claim claim,
        BigDecimal amount,
        PaymentStatus status,
        String currency,
        OffsetDateTime createdAt,
        OffsetDateTime paidAt
    ) {
        this.id = id;
        this.claim = claim;
        this.amount = amount;
        this.status = status;
        this.currency = currency;
        this.createdAt = createdAt;
        this.paidAt = paidAt;
    }

    public UUID getId() {
        return id;
    }

    public Claim getClaim() {
        return claim;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getPaidAt() {
        return paidAt;
    }

    public void changeStatus(PaymentStatus status, OffsetDateTime paidAt) {
        this.status = status;
        this.paidAt = paidAt;
    }
}
