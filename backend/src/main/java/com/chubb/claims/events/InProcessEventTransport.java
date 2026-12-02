package com.chubb.claims.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Zero-infrastructure transport for local dev and tests: delivers straight to the handlers in
 * this JVM, through the same JSON contract and idempotency guard used with Kafka.
 */
@Component
@ConditionalOnProperty(name = "app.events.transport", havingValue = "in-process", matchIfMissing = true)
public class InProcessEventTransport implements EventTransport {
    private final List<ClaimEventHandler> handlers;
    private final IdempotentDispatcher dispatcher;
    private final ObjectMapper objectMapper;

    public InProcessEventTransport(List<ClaimEventHandler> handlers, IdempotentDispatcher dispatcher, ObjectMapper objectMapper) {
        this.handlers = handlers;
        this.dispatcher = dispatcher;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(OutboxEvent row) throws Exception {
        ClaimEvent event = objectMapper.readValue(row.getPayload(), ClaimEvent.class);
        for (ClaimEventHandler handler : handlers) {
            dispatcher.dispatch(handler, event);
        }
    }
}
