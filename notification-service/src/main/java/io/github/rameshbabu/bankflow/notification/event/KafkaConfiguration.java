package io.github.rameshbabu.bankflow.notification.event;

import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.KafkaUtils;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;
import org.springframework.util.backoff.ExponentialBackOff;

/** What happens when an event cannot be processed. The other Kafka settings are in application.yml. */
@Configuration(proxyBeanMethods = false)
@Profile("kafka")
class KafkaConfiguration {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfiguration.class);

    /**
     * Tries a failed event again after 1, 2 and 4 seconds, then hands it to {@link DeadLetters}. The events behind it
     * in the same partition wait meanwhile, so the order is kept. A broken event is not tried again.
     */
    @Bean
    DefaultErrorHandler errorHandler(
            DeadLetters deadLetters,
            @Value("${bankflow.transfer-events.retries}") int retries,
            @Value("${bankflow.transfer-events.first-retry-delay}") Duration firstDelay) {
        var delays = new ExponentialBackOff(firstDelay.toMillis(), 2);
        delays.setMaxAttempts(retries);
        var handler = new DefaultErrorHandler(deadLetters, delays);
        handler.addNotRetryableExceptions(UnreadableEventException.class);
        handler.setRetryListeners((message, ex, attempt) ->
                log.warn("Attempt {} failed for {}: {}", attempt, KafkaUtils.format(message), rootCause(ex)));
        return handler;
    }

    /** As text, because the logger would add a stack trace to every attempt. {@link DeadLetters} logs the last one. */
    private static String rootCause(Exception ex) {
        return NestedExceptionUtils.getMostSpecificCause(ex).toString();
    }

    /** {@link DeadLetters} creates this topic when it is first needed. */
    @Bean
    NewTopic deadLetterTopic(@Value("${bankflow.transfer-events.dead-letter-topic}") String topic) {
        return TopicBuilder.name(topic).partitions(1).build();
    }

    /** By default a failed message is logged with its content, but account numbers must not end up in a log. */
    @Bean
    ProducerListener<Object, Object> producerListener() {
        var listener = new LoggingProducerListener<>();
        listener.setIncludeContents(false);
        return listener;
    }
}
