package com.protectyou.claims.comms;

import com.protectyou.claims.claims.Claim;
import com.protectyou.claims.shared.enums.MessageStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "repairer_message")
public class RepairerMessage {
    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "claim_id")
    private Claim claim;
    private String recipient;
    private String body;
    @Enumerated(EnumType.STRING)
    private MessageStatus status;
    private OffsetDateTime createdAt;
    private OffsetDateTime sentAt;
    private String failureReason;
    private int attemptCount;

    protected RepairerMessage() {
    }
}
