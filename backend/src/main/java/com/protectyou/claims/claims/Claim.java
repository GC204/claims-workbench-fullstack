package com.protectyou.claims.claims;

import com.protectyou.claims.policy.Policy;
import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.ClaimType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "claim")
public class Claim {
    @Id
    private UUID id;
    @Enumerated(EnumType.STRING)
    private ClaimType type;
    private String market;
    @Enumerated(EnumType.STRING)
    private ClaimStatus status;
    private LocalDate lossDate;
    private OffsetDateTime reportedDate;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_adjuster_id")
    private Adjuster assignedAdjuster;
    @Column(name = "reserve_amount", precision = 19, scale = 4)
    private BigDecimal reserveAmount;
    private String currency;
    @Version
    private long version;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "claimant_id")
    private Claimant claimant;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "policy_id")
    private Policy policy;

    protected Claim() {
    }

    public UUID getId() {
        return id;
    }

    public ClaimType getType() {
        return type;
    }

    public String getMarket() {
        return market;
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public LocalDate getLossDate() {
        return lossDate;
    }

    public OffsetDateTime getReportedDate() {
        return reportedDate;
    }

    public Adjuster getAssignedAdjuster() {
        return assignedAdjuster;
    }

    public BigDecimal getReserveAmount() {
        return reserveAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public long getVersion() {
        return version;
    }

    public Claimant getClaimant() {
        return claimant;
    }

    public Policy getPolicy() {
        return policy;
    }

    public void setStatus(ClaimStatus status) {
        this.status = status;
    }

    public void setReserveAmount(BigDecimal reserveAmount) {
        this.reserveAmount = reserveAmount;
    }
}
