package com.chubb.claims.events;

/** How an outbox row leaves the service. Swapped by app.events.transport. */
public interface EventTransport {
    void publish(OutboxEvent event) throws Exception;
}
