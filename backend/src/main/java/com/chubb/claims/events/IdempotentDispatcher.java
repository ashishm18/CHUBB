package com.chubb.claims.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;

/**
 * Runs a handler at most once per (consumer, eventId). The handler's side effects and the
 * processed_event marker commit in the same transaction, so a crash between them is impossible.
 */
@Component
public class IdempotentDispatcher {
    private static final Logger log = LoggerFactory.getLogger(IdempotentDispatcher.class);

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public IdempotentDispatcher(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public void dispatch(ClaimEventHandler handler, ClaimEvent event) {
        Integer seen = jdbc.queryForObject(
                "select count(*) from processed_event where consumer = ? and event_id = ?",
                Integer.class, handler.consumerName(), event.eventId());
        if (seen != null && seen > 0) {
            log.debug("Skipping duplicate {} for {}", event.eventId(), handler.consumerName());
            return;
        }
        handler.handle(event);
        jdbc.update("insert into processed_event(consumer, event_id, processed_at) values (?, ?, ?)",
                handler.consumerName(), event.eventId(), Timestamp.from(clock.instant()));
    }
}
