package io.github.rameshbabu.bankflow.notification.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.times;

import io.github.rameshbabu.bankflow.notification.PostgresTest;
import io.github.rameshbabu.bankflow.notification.message.Notification;
import io.github.rameshbabu.bankflow.notification.message.NotificationSender;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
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
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;

/** From a real Kafka to the notifications, with the profiles of a real installation. */
@SpringBootTest(properties = {
    // Shorter than in application.yml, so the tests do not take long.
    "bankflow.transfer-events.first-retry-delay=50ms",
    "spring.kafka.consumer.properties.metadata.max.age.ms=500"
})
@ActiveProfiles({"postgres", "kafka"})
@PostgresTest
@Import(KafkaNotificationIT.Broker.class)
@ExtendWith(OutputCaptureExtension.class)
class KafkaNotificationIT {

    private static final String TOPIC = "transfer-events";
    private static final String PAYER = "100000000001";
    private static final String RECEIVER = "100000000002";
    private static final String PAYLOAD =
            "{\"fromAccountNumber\":\"%s\",\"toAccountNumber\":\"%s\",\"amount\":10,\"currency\":\"USD\"}"
                    .formatted(PAYER, RECEIVER);

    @TestConfiguration(proxyBeanMethods = false)
    static class Broker {

        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return new KafkaContainer("apache/kafka:4.2.2");
        }
    }

    @Autowired
    private KafkaTemplate<String, String> template;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private KafkaContainer kafka;

    @MockitoSpyBean
    private NotificationSender sender;

    /** The service is already running here, so it must find a topic that is created after its start. */
    @BeforeEach
    void createTheTopicLikeTheTransferService() throws Exception {
        try (var admin = Admin.create(Map.of("bootstrap.servers", kafka.getBootstrapServers()))) {
            if (!admin.listTopics().names().get().contains(TOPIC)) {
                admin.createTopics(List.of(new NewTopic(TOPIC, 3, (short) 1))).all().get();
            }
            assertThat(admin.describeTopics(List.of(TOPIC)).allTopicNames().get().get(TOPIC).partitions())
                    .hasSize(3);
        }
    }

    /** All messages of a test have the same key, so they are in one partition and arrive in order. */
    private void publish(UUID eventId, String payload) {
        var message = new ProducerRecord<>(TOPIC, "same key", payload);
        message.headers()
                .add("event-id", eventId.toString().getBytes(StandardCharsets.UTF_8))
                .add("event-type", "TransferPosted".getBytes(StandardCharsets.UTF_8));
        template.send(message).join();
    }

    private List<String> notified(UUID eventId) {
        return jdbc.sql("select account_number from notification where event_id = :id order by account_number")
                .param("id", eventId)
                .query(String.class)
                .list();
    }

    private void waitUntilBothAreNotified(UUID eventId) {
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(notified(eventId)).containsExactly(PAYER, RECEIVER));
    }

    private static Notification to(String account, UUID eventId) {
        return argThat(n -> n != null
                && n.getEventId().equals(eventId)
                && n.getAccountNumber().equals(account));
    }

    /** The messages in the dead-letter topic about this event. Reads until the current end. */
    private List<ConsumerRecord<String, String>> deadLetters(UUID eventId) {
        Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers());
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            var partition = new TopicPartition("transfer-events-dlt", 0);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));
            long end = consumer.endOffsets(List.of(partition)).get(partition);
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            while (consumer.position(partition) < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    if (eventId.toString().equals(header(message, "event-id"))) {
                        found.add(message);
                    }
                });
            }
            return found;
        }
    }

    private static String header(ConsumerRecord<String, String> message, String name) {
        return new String(message.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    @Test
    void anEventThatArrivesTwiceNotifiesBothSidesOnce(CapturedOutput log) {
        UUID event = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        publish(event, PAYLOAD);
        publish(event, PAYLOAD);
        publish(next, PAYLOAD);

        waitUntilBothAreNotified(next); // so the repeated one is done, too
        assertThat(notified(event)).containsExactly(PAYER, RECEIVER);
        then(sender).should(times(1)).send(to(PAYER, event));
        then(sender).should(times(1)).send(to(RECEIVER, event));
        assertThat(log).contains("You sent 10.00 USD to account ****0002.").doesNotContain(PAYER, RECEIVER);
    }

    @Test
    void afterAShortFailureOnlyTheMissingMessageIsSentAgain() {
        UUID event = UUID.randomUUID();
        willThrow(new IllegalStateException("mail server down"))
                .willThrow(new IllegalStateException("mail server down"))
                .willCallRealMethod()
                .given(sender)
                .send(to(RECEIVER, event));

        publish(event, PAYLOAD);

        waitUntilBothAreNotified(event);
        then(sender).should(times(1)).send(to(PAYER, event));
        then(sender).should(times(3)).send(to(RECEIVER, event));
    }

    @Test
    void afterTheLastRetryTheEventGoesToTheDeadLetterTopicAndTheNextOneIsProcessed(CapturedOutput log) {
        UUID failing = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        willThrow(new IllegalStateException("mail server down")).given(sender).send(to(PAYER, failing));

        publish(failing, PAYLOAD);
        publish(next, PAYLOAD);

        waitUntilBothAreNotified(next);
        then(sender).should(times(4)).send(to(PAYER, failing)); // the first attempt and 3 retries
        assertThat(notified(failing)).isEmpty();
        assertThat(deadLetters(failing)).singleElement().satisfies(message -> {
            assertThat(message.key()).isEqualTo("same key");
            assertThat(message.value()).isEqualTo(PAYLOAD);
            assertThat(header(message, "event-type")).isEqualTo("TransferPosted");
            assertThat(header(message, "kafka_dlt-original-topic")).isEqualTo(TOPIC);
            assertThat(header(message, "kafka_dlt-exception-message")).contains("mail server down");
        });
        assertThat(log)
                .contains("Attempt 1 failed for transfer-events-", "mail server down", "Gave up on transfer-events-")
                .doesNotContain(PAYER, RECEIVER);
    }

    @Test
    void aBrokenEventGoesThereWithoutRetries(CapturedOutput log) {
        UUID broken = UUID.randomUUID();
        UUID next = UUID.randomUUID();

        publish(broken, "{\"fromAccountNumber\":\"" + PAYER + "\"");
        publish(next, PAYLOAD);

        waitUntilBothAreNotified(next);
        assertThat(deadLetters(broken)).hasSize(1);
        then(sender).should(times(2)).send(any()); // only the next one
        assertThat(log).contains("Not a valid TransferPosted event").doesNotContain(PAYER, RECEIVER);
    }
}
