package com.chubb.claims.events;

import com.chubb.claims.exposure.ExposureProjectionHandler;
import com.chubb.claims.notification.NotificationHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.FixedBackOff;

/** Everything Kafka-specific. Only active with app.events.transport=kafka. */
@Configuration
@ConditionalOnProperty(name = "app.events.transport", havingValue = "kafka")
public class KafkaEventConfig {

    @Bean
    NewTopic claimEventsTopic(@Value("${app.events.topic}") String topic) {
        return TopicBuilder.name(topic).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic claimEventsDlt(@Value("${app.events.topic}") String topic) {
        return TopicBuilder.name(topic + ".DLT").partitions(1).replicas(1).build();
    }

    /** Retry 3x with 1s back-off, then park the message on <topic>.DLT instead of blocking the partition. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(template), new FixedBackOff(1000L, 3));
    }

    /**
     * One consumer group per handler: each read model progresses (and fails) independently,
     * and either could be extracted into its own deployable without changing the producer.
     */
    @Component
    @ConditionalOnProperty(name = "app.events.transport", havingValue = "kafka")
    static class Listeners {
        private final IdempotentDispatcher dispatcher;
        private final NotificationHandler notifications;
        private final ExposureProjectionHandler exposure;
        private final ObjectMapper objectMapper;

        Listeners(IdempotentDispatcher dispatcher, NotificationHandler notifications,
                  ExposureProjectionHandler exposure, ObjectMapper objectMapper) {
            this.dispatcher = dispatcher;
            this.notifications = notifications;
            this.exposure = exposure;
            this.objectMapper = objectMapper;
        }

        @KafkaListener(topics = "${app.events.topic}", groupId = NotificationHandler.CONSUMER)
        void onNotification(String payload) throws Exception {
            dispatcher.dispatch(notifications, objectMapper.readValue(payload, ClaimEvent.class));
        }

        @KafkaListener(topics = "${app.events.topic}", groupId = ExposureProjectionHandler.CONSUMER)
        void onExposure(String payload) throws Exception {
            dispatcher.dispatch(exposure, objectMapper.readValue(payload, ClaimEvent.class));
        }
    }
}
