package com.chubb.claims.events;

import com.chubb.claims.exposure.ClaimExposureViewRepository;
import com.chubb.claims.notification.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Proves the Kafka path end to end without Docker: seed data -> outbox -> relay -> Kafka ->
 * two independent consumer groups -> notification + exposure read models.
 */
@SpringBootTest(properties = {
        "app.events.transport=kafka",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@EmbeddedKafka(partitions = 3, topics = {"claims.claim-events.v1", "claims.claim-events.v1.DLT"})
@DirtiesContext
class KafkaTransportIntegrationTest {

    @Autowired OutboxRepository outbox;
    @Autowired ClaimExposureViewRepository exposure;
    @Autowired NotificationRepository notifications;
    @Autowired EventTransport transport;

    @Test
    void seededEventsFlowThroughKafkaIntoBothReadModels() {
        assertThat(transport).isInstanceOf(KafkaEventTransport.class);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(outbox.countByPublishedAtIsNull()).isZero();
            assertThat(exposure.count()).isEqualTo(8);
            assertThat(notifications.count()).isGreaterThan(0);
        });
    }
}
