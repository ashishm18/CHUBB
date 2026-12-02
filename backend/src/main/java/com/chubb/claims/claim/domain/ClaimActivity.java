package com.chubb.claims.claim.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** Append-only timeline entry. Doubles as the audit trail and the claimant conversation. */
@Entity
@Table(name = "claim_activity")
public class ClaimActivity {
    @Id
    private UUID id;
    private UUID claimId;
    @Enumerated(EnumType.STRING)
    private ActivityType type;
    private UUID actorId;
    private String actorName;
    private String message;
    private boolean internal;
    private Instant createdAt;

    protected ClaimActivity() { }

    public ClaimActivity(UUID claimId, ActivityType type, UUID actorId, String actorName,
                         String message, boolean internal, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.claimId = claimId;
        this.type = type;
        this.actorId = actorId;
        this.actorName = actorName;
        this.message = message;
        this.internal = internal;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getClaimId() { return claimId; }
    public ActivityType getType() { return type; }
    public UUID getActorId() { return actorId; }
    public String getActorName() { return actorName; }
    public String getMessage() { return message; }
    public boolean isInternal() { return internal; }
    public Instant getCreatedAt() { return createdAt; }
}
