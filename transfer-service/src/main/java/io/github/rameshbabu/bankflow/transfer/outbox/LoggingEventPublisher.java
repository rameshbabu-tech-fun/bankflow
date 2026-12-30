package io.github.rameshbabu.bankflow.transfer.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * For local runs without Kafka: it only writes to the log that an event was sent. No other service receives
 * the event, so it says so once at startup.
 */
@Component
@Profile("!kafka")
class LoggingEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingEventPublisher.class);

    LoggingEventPublisher() {
        log.warn("Events go only to this log. Use the \"kafka\" profile to send them to other services.");
    }

    @Override
    public void publish(OutboxEvent event) {
        log.info("Published {}", event);
    }
}
