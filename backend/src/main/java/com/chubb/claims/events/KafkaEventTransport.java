package com.chubb.claims.events;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Publishes outbox rows to Kafka. Key = claimId, so all events for one claim land on the same
 * partition and are consumed in order.
 */
@Component
@ConditionalOnProperty(name = "app.events.transport", havingValue = "kafka")
public class KafkaEventTransport implements EventTransport {
    private final KafkaTemplate<String, String> kafka;
    private final String topic;

    public KafkaEventTransport(KafkaTemplate<String, String> kafka, @Value("${app.events.topic}") String topic) {
        this.kafka = kafka;
        this.topic = topic;
    }

    @Override
    public void publish(OutboxEvent row) throws Exception {
        // Block for the broker ack: the row is only marked published once Kafka has it (acks=all).
        kafka.send(topic, row.getAggregateId().toString(), row.getPayload()).get(10, TimeUnit.SECONDS);
    }
}
