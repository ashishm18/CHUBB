package com.chubb.claims.events;

import com.chubb.claims.claim.domain.ClaimStatus;
import com.chubb.claims.policy.ProductType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Public, versioned event contract published to topic claims.claim-events.v1 (key = claimId).
 *
 * Event-carried state transfer: each event carries a snapshot of the claim's financially relevant
 * state plus {@code claimRevision}. Consumers can therefore upsert their read models without calling
 * back into this service, and can discard stale/out-of-order events by comparing revisions.
 */
public record ClaimEvent(
        int schemaVersion,
        UUID eventId,
        ClaimEventType eventType,
        Instant occurredAt,
        UUID claimId,
        String claimNumber,
        long claimRevision,
        ClaimStatus status,
        ClaimStatus previousStatus,
        ProductType productType,
        String market,
        String currency,
        BigDecimal reserveAmount,
        BigDecimal approvedAmount,
        BigDecimal paidAmount,
        UUID claimantId,
        UUID assignedHandlerId,
        UUID actorId,
        String message) {

    public static final int SCHEMA_VERSION = 1;
}
