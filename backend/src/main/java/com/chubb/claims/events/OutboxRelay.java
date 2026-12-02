package com.chubb.claims.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;

/**
 * Polls the outbox and hands unpublished rows to the transport, in insertion order.
 *
 * Delivery is at-least-once: if the process dies after the send but before marking the row,
 * the event is re-sent and consumers de-duplicate. On the first failure the batch stops, so
 * a later event for a claim is never published ahead of an earlier one.
 *
 * Single-instance assumption: with >1 replica this needs SELECT ... FOR UPDATE SKIP LOCKED
 * or a leader lock (e.g. ShedLock), or replacing the poller with CDC (Debezium).
 */
@Component
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final EventTransport transport;
    private final Clock clock;

    public OutboxRelay(OutboxRepository outbox, EventTransport transport, Clock clock) {
        this.outbox = outbox;
        this.transport = transport;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.events.relay-interval-ms:1000}")
    public void scheduledRelay() {
        publishPending();
    }

    /** @return number of events published in this pass */
    public synchronized int publishPending() {
        List<OutboxEvent> batch = outbox.findTop100ByPublishedAtIsNullOrderByIdAsc();
        int published = 0;
        for (OutboxEvent row : batch) {
            try {
                transport.publish(row);
                row.markPublished(clock.instant());
                outbox.save(row);
                published++;
            } catch (Exception e) {
                row.markFailedAttempt();
                outbox.save(row);
                log.warn("Outbox publish failed for event {} (attempt {}): {}", row.getEventId(), row.getAttempts(), e.toString());
                break;
            }
        }
        return published;
    }
}
