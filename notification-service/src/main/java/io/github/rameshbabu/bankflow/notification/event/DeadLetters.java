package io.github.rameshbabu.bankflow.notification.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.support.KafkaUtils;
import org.springframework.stereotype.Component;

/**
 * Puts an event that cannot be processed into the dead-letter topic, where a person can look at it, so the events
 * behind it do not have to wait. The copy has the same key, value and headers, plus headers with the reason.
 *
 * <p>If this fails too, it throws, and the event is tried again from the start. So no event is ever dropped.
 */
@Component
@Profile("kafka")
class DeadLetters implements ConsumerRecordRecoverer {

    private static final int ANY_PARTITION = -1;

    private static final Logger log = LoggerFactory.getLogger(DeadLetters.class);

    private final KafkaAdmin admin;
    private final DeadLetterPublishingRecoverer publisher;
    private final String topic;
    private volatile boolean topicExists;

    DeadLetters(
            KafkaTemplate<String, String> kafka,
            KafkaAdmin admin,
            @Value("${bankflow.transfer-events.dead-letter-topic}") String topic) {
        this.admin = admin;
        this.topic = topic;
        this.publisher =
                new DeadLetterPublishingRecoverer(kafka, (message, ex) -> new TopicPartition(topic, ANY_PARTITION));
    }

    @Override
    public void accept(ConsumerRecord<?, ?> message, Exception reason) {
        makeSureTheTopicExists();
        publisher.accept(message, reason); // returns only after Kafka has confirmed
        log.error("Gave up on {}, it is now in {}", KafkaUtils.format(message), topic, reason);
    }

    /** Before the first use and not at startup, because the service must also start while Kafka is down. */
    private void makeSureTheTopicExists() {
        if (!topicExists) {
            if (!admin.initialize()) {
                throw new IllegalStateException("Could not check or create the topic " + topic);
            }
            topicExists = true;
        }
    }
}
