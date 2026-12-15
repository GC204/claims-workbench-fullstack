package com.protectyou.claims.shared;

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
@Table(name = "idempotency_record")
public class IdempotencyRecord {
    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "adjuster_id")
    private Adjuster adjuster;
    @Column(name = "key")
    private String key;
    private String endpoint;
    private String requestHash;
    private int responseStatus;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> responseBody;
    private OffsetDateTime createdAt;

    protected IdempotencyRecord() {
    }

    public IdempotencyRecord(
        UUID id,
        Adjuster adjuster,
        String key,
        String endpoint,
        String requestHash,
        int responseStatus,
        Map<String, Object> responseBody,
        OffsetDateTime createdAt
    ) {
        this.id = id;
        this.adjuster = adjuster;
        this.key = key;
        this.endpoint = endpoint;
        this.requestHash = requestHash;
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public Adjuster getAdjuster() {
        return adjuster;
    }

    public String getKey() {
        return key;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public int getResponseStatus() {
        return responseStatus;
    }

    public Map<String, Object> getResponseBody() {
        return responseBody;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void complete(int responseStatus, Map<String, Object> responseBody) {
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
    }
}
