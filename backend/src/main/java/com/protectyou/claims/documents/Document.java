package com.protectyou.claims.documents;

import com.protectyou.claims.claims.Claim;
import com.protectyou.claims.shared.Adjuster;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "document")
public class Document {
    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "claim_id")
    private Claim claim;
    private String name;
    private String contentType;
    private long sizeBytes;
    private String storagePath;
    private OffsetDateTime uploadedAt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by_adjuster_id")
    private Adjuster uploadedByAdjuster;

    protected Document() {
    }
}
