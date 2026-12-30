package io.github.rameshbabu.bankflow.transfer.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rameshbabu.bankflow.transfer.PostgresTest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.kafka.KafkaContainer;

/** From the outbox to a real Kafka, with the profiles of a real installation. The tests start each run themselves. */
@SpringBootTest(properties = {
    "bankflow.outbox.poll-interval=1h",
    // Shorter than in application.yml, so the outage test does not take long.
    "spring.kafka.producer.properties.max.block.ms=1000",
    "spring.kafka.producer.properties.request.timeout.ms=1000",
    "spring.kafka.producer.properties.delivery.timeout.ms=2000"
})
@ActiveProfiles({"postgres", "kafka"})
@PostgresTest
@Import(KafkaOutboxIT.Broker.class)
@ExtendWith(OutputCaptureExtension.class)
class KafkaOutboxIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class Broker {

        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return new KafkaContainer("apache/kafka:4.2.2");
        }
    }

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private KafkaContainer kafka;

    @BeforeEach
    void startEmpty() {
        jdbc.sql("delete from outbox_event").update();
        jdbc.sql("delete from transfer").update();
    }

    /** Saves a waiting event, and the transfer that it belongs to. Both have the returned id. */
    private String waiting() {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        insert into transfer (id, idempotency_key, from_account_number, to_account_number, amount,
                                              currency, status, created_at, completed_at, version)
                        values (:id, :id, '100000000001', '100000000002', 10, 'USD', 'POSTED', now(), now(), 1)
                        """).param("id", id).update();
        jdbc.sql("""
                        insert into outbox_event (id, type, transfer_id, payload, created_at)
                        values (:id, 'TransferPosted', :id, :payload, now())
                        """).param("id", id).param("payload", payload(id)).update();
        return id.toString();
    }

    private static String payload(Object id) {
        return "{\"transferId\":\"%s\"}".formatted(id);
    }

    private long stillWaiting() {
        return jdbc.sql("select count(*) from outbox_event where published_at is null")
                .query(Long.class)
                .single();
    }

    /** Everything in the topic with this key, read like any other service would. */
    private List<ConsumerRecord<String, String>> received(String key) {
        Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers());
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            var partitions = consumer.partitionsFor("transfer-events").stream()
                    .map(p -> new TopicPartition(p.topic(), p.partition()))
                    .toList();
            assertThat(partitions).hasSize(3); // the topic was created by KafkaConfiguration, not by a default
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            var ends = consumer.endOffsets(partitions);
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            while (partitions.stream().anyMatch(p -> consumer.position(p) < ends.get(p))) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    if (key.equals(message.key())) {
                        found.add(message);
                    }
                });
            }
            return found;
        }
    }

    @Test
    void aWaitingEventArrivesInTheTopicOnce() {
        String id = waiting();

        relay.publishWaiting();
        relay.publishWaiting();

        assertThat(stillWaiting()).isZero();
        assertThat(received(id)).singleElement().satisfies(message -> {
            assertThat(message.value()).isEqualTo(payload(id));
            assertThat(header(message, "event-id")).isEqualTo(id);
            assertThat(header(message, "event-type")).isEqualTo("TransferPosted");
        });
    }

    /** During the outage the event waits in the database. It may arrive twice, but it must arrive. */
    @Test
    void anEventSurvivesAnOutageOfKafka(CapturedOutput log) {
        var docker = kafka.getDockerClient();
        docker.pauseContainerCmd(kafka.getContainerId()).exec();
        String id;
        try {
            id = waiting();
            relay.publishWaiting();
            assertThat(stillWaiting()).isEqualTo(1);
            assertThat(log).contains("Could not publish").doesNotContain(payload(id));
        } finally {
            docker.unpauseContainerCmd(kafka.getContainerId()).exec();
        }

        for (int attempt = 0; attempt < 10 && stillWaiting() > 0; attempt++) {
            relay.publishWaiting();
        }

        assertThat(stillWaiting()).isZero();
        assertThat(received(id)).isNotEmpty().allSatisfy(message -> assertThat(header(message, "event-id"))
                .isEqualTo(id));
    }

    private static String header(ConsumerRecord<String, String> message, String name) {
        return new String(message.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
