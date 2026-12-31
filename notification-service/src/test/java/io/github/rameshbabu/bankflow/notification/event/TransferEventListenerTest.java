package io.github.rameshbabu.bankflow.notification.event;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;

import io.github.rameshbabu.bankflow.notification.message.NotificationService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** From a Kafka message to two notifications, or to a clear refusal. */
class TransferEventListenerTest {

    private static final String EVENT_ID = "aaaaaaaa-0000-0000-0000-000000000001";
    private static final String EVENT = """
            {"transferId":"aaaaaaaa-0000-0000-0000-000000000002","fromAccountNumber":"100000000001",
             "toAccountNumber":"100000000002","amount":25.0000,"currency":"USD","description":null,
             "postedAt":"2026-03-01T09:00:00Z","addedLater":"must be ignored"}
            """;

    private final NotificationService notifications = mock();
    private final TransferEventListener listener =
            new TransferEventListener(notifications, JsonMapper.builder().build());

    private static ConsumerRecord<String, String> message(String id, String type, String value) {
        var message = new ConsumerRecord<>("some-topic", 0, 0, "key", value);
        if (id != null) {
            message.headers().add("event-id", id.getBytes(StandardCharsets.UTF_8));
        }
        if (type != null) {
            message.headers().add("event-type", type.getBytes(StandardCharsets.UTF_8));
        }
        return message;
    }

    private void isUnreadable(ConsumerRecord<String, String> message) {
        assertThatExceptionOfType(UnreadableEventException.class)
                .isThrownBy(() -> listener.receive(message))
                .withNoCause() // a cause could quote the event, and the exception is logged
                .withMessageNotContaining("1000000000");
        then(notifications).shouldHaveNoInteractions();
    }

    @Test
    void tellsBothSidesWithoutTheOtherSidesFullAccountNumber() {
        listener.receive(message(EVENT_ID, "TransferPosted", EVENT));

        UUID id = UUID.fromString(EVENT_ID);
        then(notifications).should().notifyOnce(id, "100000000001", "You sent 25.00 USD to account ****0002.");
        then(notifications).should().notifyOnce(id, "100000000002", "You received 25.00 USD from account ****0001.");
        then(notifications).shouldHaveNoMoreInteractions();
    }

    @Test
    void ignoresOtherTypesOfEvents() {
        listener.receive(message(EVENT_ID, "SomethingNew", "not even JSON"));

        then(notifications).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not a UUID"})
    void refusesAnEventWithoutAValidId(String id) {
        isUnreadable(message(id, "TransferPosted", EVENT));
    }

    @Test
    void refusesAnEventWithoutAType() {
        isUnreadable(message(EVENT_ID, null, EVENT));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "",
                "null",
                "{}",
                "{\"fromAccountNumber\": \"1000000000",
                "{\"fromAccountNumber\":\"100000000001\",\"toAccountNumber\":\"10000000000X\",\"amount\":1,\"currency\":\"USD\"}",
                "{\"fromAccountNumber\":\"100000000001\",\"toAccountNumber\":\"100000000002\",\"currency\":\"USD\"}",
                "{\"fromAccountNumber\":\"100000000001\",\"toAccountNumber\":\"100000000002\",\"amount\":0,\"currency\":\"USD\"}",
                "{\"fromAccountNumber\":\"100000000001\",\"toAccountNumber\":\"100000000002\",\"amount\":1}",
                "{\"fromAccountNumber\":\"100000000001\",\"toAccountNumber\":\"100000000002\",\"amount\":1,\"currency\":\"1000000000\"}"
            })
    void refusesABrokenOrIncompleteEvent(String value) {
        isUnreadable(message(EVENT_ID, "TransferPosted", value));
    }
}
