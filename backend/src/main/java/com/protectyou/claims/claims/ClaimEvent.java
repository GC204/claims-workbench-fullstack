package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "claim_event")
public class ClaimEvent {
    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "claim_id")
    private Claim claim;
    private String eventType;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> payload;
    private OffsetDateTime occurredAt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_adjuster_id")
    private Adjuster actorAdjuster;

    protected ClaimEvent() {
    }

    public ClaimEvent(
        UUID id,
        Claim claim,
        String eventType,
        Map<String, Object> payload,
        OffsetDateTime occurredAt,
        Adjuster actorAdjuster
    ) {
        this.id = id;
        this.claim = claim;
        this.eventType = eventType;
        this.payload = payload;
        this.occurredAt = occurredAt;
        this.actorAdjuster = actorAdjuster;
    }

    public UUID getId() {
        return id;
    }

    public Claim getClaim() {
        return claim;
    }

    public String getEventType() {
        return eventType;
    }

    public Map<String, Object> getPayload() {
        return payload;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public Adjuster getActorAdjuster() {
        return actorAdjuster;
    }
}
