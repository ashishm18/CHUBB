package com.chubb.claims.notification;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification")
public class Notification {
    @Id
    private UUID id;
    private UUID recipientId;
    private UUID claimId;
    private String claimNumber;
    private String message;
    @Column(name = "is_read")
    private boolean read;
    private Instant createdAt;

    protected Notification() { }

    public Notification(UUID recipientId, UUID claimId, String claimNumber, String message, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.recipientId = recipientId;
        this.claimId = claimId;
        this.claimNumber = claimNumber;
        this.message = message;
        this.createdAt = createdAt;
    }

    public void markRead() { this.read = true; }

    public UUID getId() { return id; }
    public UUID getRecipientId() { return recipientId; }
    public UUID getClaimId() { return claimId; }
    public String getClaimNumber() { return claimNumber; }
    public String getMessage() { return message; }
    public boolean isRead() { return read; }
    public Instant getCreatedAt() { return createdAt; }
}
