package io.github.rameshbabu.bankflow.transfer.outbox;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;

/** What {@link KafkaEventPublisher} needs besides the settings in application.yml. */
@Configuration(proxyBeanMethods = false)
@Profile("kafka")
class KafkaConfiguration {

    /**
     * {@link KafkaEventPublisher} creates this topic if it does not exist yet. With 3 partitions, up to 3 receivers of
     * one group can share the work. How many copies to keep is the broker's choice.
     */
    @Bean
    NewTopic transferEvents(@Value("${bankflow.outbox.topic}") String topic) {
        return TopicBuilder.name(topic).partitions(3).build();
    }

    /** By default a failed message is logged with its content, but account numbers must not end up in a log. */
    @Bean
    ProducerListener<Object, Object> producerListener() {
        var listener = new LoggingProducerListener<>();
        listener.setIncludeContents(false);
        return listener;
    }
}
