package io.github.rameshbabu.bankflow.transfer.outbox;

import java.nio.charset.StandardCharsets;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Sends events to a Kafka topic. The message is the event's JSON; its id and type travel as headers, so a
 * receiver can skip a repeated event, or a type it does not know, without reading the JSON.
 */
@Component
@Profile("kafka")
class KafkaEventPublisher implements EventPublisher {

    static final String EVENT_ID = "event-id";
    static final String EVENT_TYPE = "event-type";

    private static final Logger log = LoggerFactory.getLogger(KafkaEventPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final KafkaAdmin admin;
    private final String topic;
    private volatile boolean topicExists;

    KafkaEventPublisher(
            KafkaTemplate<String, String> kafka,
            KafkaAdmin admin,
            @Value("${bankflow.outbox.topic}") String topic) {
        this.kafka = kafka;
        this.admin = admin;
        this.topic = topic;
    }

    /**
     * Waits until Kafka confirms the event ({@code join}) and throws if it does not. The producer's timeouts
     * in application.yml limit how long that takes.
     */
    @Override
    public void publish(OutboxEvent event) {
        makeSureTheTopicExists();
        // Kafka keeps messages with the same key in order, so the events of one transfer stay in order.
        var message = new ProducerRecord<>(topic, event.getTransferId().toString(), event.getPayload());
        message.headers()
                .add(EVENT_ID, event.getId().toString().getBytes(StandardCharsets.UTF_8))
                .add(EVENT_TYPE, event.getType().getBytes(StandardCharsets.UTF_8));

        var stored = kafka.send(message).join().getRecordMetadata();
        log.info("Published {} to {}", event, stored); // "topic-partition@offset"
    }

    /**
     * Before the first event and not at startup, because the service must also start while Kafka is down. If the
     * topic were still missing when an event is sent, the broker could create it with the wrong settings.
     */
    private void makeSureTheTopicExists() {
        if (!topicExists) {
            if (!admin.initialize()) {
                throw new IllegalStateException("Could not check or create the topic " + topic);
            }
            topicExists = true;
        }
    }
}
