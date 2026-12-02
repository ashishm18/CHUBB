package com.chubb.claims.events;

import com.chubb.claims.claim.domain.Claim;
import com.chubb.claims.claim.domain.ClaimStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/**
 * Writes domain events to the transactional outbox.
 *
 * MANDATORY propagation: an event may only be recorded inside the same DB transaction
 * that changes the claim. Either both commit or neither does - no dual-write problem.
 */
@Component
public class ClaimEventRecorder {
    private final OutboxRepository outbox;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ClaimEventRecorder(OutboxRepository outbox, ObjectMapper objectMapper, Clock clock) {
        this.outbox = outbox;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ClaimEvent record(Claim claim, ClaimEventType type, ClaimStatus previousStatus, UUID actorId, String message) {
        ClaimEvent event = new ClaimEvent(
                ClaimEvent.SCHEMA_VERSION, UUID.randomUUID(), type, clock.instant(),
                claim.getId(), claim.getClaimNumber(), claim.getRevision(),
                claim.getStatus(), previousStatus, claim.getProductType(), claim.getMarket(), claim.getCurrency(),
                claim.getReserveAmount(), claim.getApprovedAmount(), claim.getPaidAmount(),
                claim.getClaimantId(), claim.getAssignedHandlerId(), actorId, message);
        try {
            outbox.save(new OutboxEvent(event.eventId(), claim.getId(), type.name(),
                    objectMapper.writeValueAsString(event), event.occurredAt()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise event " + type, e);
        }
        return event;
    }
}
