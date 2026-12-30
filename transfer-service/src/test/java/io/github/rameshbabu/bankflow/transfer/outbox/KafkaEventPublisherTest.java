package io.github.rameshbabu.bankflow.transfer.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;

/** What is sent, and when {@code publish} returns. Kafka's own mock producer lets the test decide on the answer. */
@Timeout(10)
class KafkaEventPublisherTest {

    private final MockProducer<String, String> producer =
            new MockProducer<>(false, null, new StringSerializer(), new StringSerializer()) {
                @Override
                public void close(Duration timeout) {
                    // KafkaTemplate closes it after every message, but a test may send more than one.
                }
            };
    private final KafkaAdmin admin = mock();
    private final EventPublisher publisher =
            new KafkaEventPublisher(new KafkaTemplate<>(() -> producer), admin, "some-topic");
    private final OutboxEvent event = new OutboxEvent("TransferPosted", UUID.randomUUID(), "{\"amount\":10}");

    @BeforeEach
    void theTopicCanBeCreated() {
        given(admin.initialize()).willReturn(true);
    }

    private CompletableFuture<Void> publishAndWaitUntilSent() throws InterruptedException {
        CompletableFuture<Void> publishing = CompletableFuture.runAsync(() -> publisher.publish(event));
        while (producer.history().isEmpty() && !publishing.isDone()) {
            Thread.sleep(5);
        }
        return publishing;
    }

    @Test
    void sendsThePayloadWithTheTransferAsKeyAndIdAndTypeAsHeaders() throws Exception {
        CompletableFuture<Void> publishing = publishAndWaitUntilSent();
        producer.completeNext();
        publishing.get(5, TimeUnit.SECONDS);

        assertThat(producer.history()).singleElement().satisfies(message -> {
            assertThat(message.topic()).isEqualTo("some-topic");
            assertThat(message.key()).isEqualTo(event.getTransferId().toString());
            assertThat(message.value()).isEqualTo("{\"amount\":10}");
            assertThat(message.headers())
                    .extracting(header -> header.key() + "=" + new String(header.value(), StandardCharsets.UTF_8))
                    .containsExactly("event-id=" + event.getId(), "event-type=TransferPosted");
        });
    }

    /** Returning earlier would mark an event as published that Kafka may never store. */
    @Test
    void returnsOnlyAfterKafkaHasConfirmed() throws Exception {
        CompletableFuture<Void> publishing = publishAndWaitUntilSent();
        Thread.sleep(100);
        assertThat(publishing).isNotDone();

        producer.completeNext();
        assertThat(publishing).succeedsWithin(5, TimeUnit.SECONDS);
    }

    @Test
    void throwsWhenKafkaDoesNotConfirm() throws Exception {
        CompletableFuture<Void> publishing = publishAndWaitUntilSent();
        producer.errorNext(new TimeoutException("no answer"));

        assertThatExceptionOfType(CompletionException.class)
                .isThrownBy(publishing::join)
                .withRootCauseInstanceOf(TimeoutException.class);
    }

    @Test
    void sendsNothingUntilTheTopicExistsAndThenStopsAsking() throws Exception {
        given(admin.initialize()).willReturn(false).willReturn(true);

        assertThatExceptionOfType(IllegalStateException.class).isThrownBy(() -> publisher.publish(event));
        assertThat(producer.history()).isEmpty();

        for (int i = 0; i < 2; i++) {
            producer.clear();
            CompletableFuture<Void> publishing = publishAndWaitUntilSent();
            producer.completeNext();
            publishing.get(5, TimeUnit.SECONDS);
        }
        then(admin).should(times(2)).initialize();
    }
}
