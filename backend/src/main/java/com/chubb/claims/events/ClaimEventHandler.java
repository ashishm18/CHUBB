package com.chubb.claims.events;

/**
 * A downstream consumer of claim events. Implementations must tolerate redelivery
 * (at-least-once); {@link IdempotentDispatcher} de-duplicates by eventId per consumer.
 */
public interface ClaimEventHandler {
    /** Stable consumer name: used as the Kafka consumer group and the idempotency key. */
    String consumerName();

    void handle(ClaimEvent event);
}
