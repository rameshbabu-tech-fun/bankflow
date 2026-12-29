package io.github.rameshbabu.bankflow.transfer.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;

/** The relay with real commits, so it has its own database. The tests start each run themselves. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:outbox-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
    "bankflow.outbox.poll-interval=1h"
})
class OutboxRelayTest {

    private static final Instant START = Instant.parse("2026-03-01T09:00:00Z");

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private Outbox outbox;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private EventPublisher publisher;

    /** The payloads that the publisher has sent, in order. */
    private final List<String> sent = new ArrayList<>();

    @BeforeEach
    void startEmpty() {
        jdbc.sql("delete from outbox_event").update();
        jdbc.sql("delete from transfer").update();
        willAnswer(call -> sent.add(payloadOf(call.getArgument(0)))).given(publisher).publish(any());
    }

    private static String payloadOf(OutboxEvent event) {
        return event.getPayload();
    }

    /** Saves a waiting event, and the transfer that it belongs to. */
    private void waiting(String payload, int second) {
        UUID id = UUID.randomUUID();
        Map<String, Object> values =
                Map.of("id", id, "payload", payload, "at", START.plusSeconds(second).atOffset(ZoneOffset.UTC));
        jdbc.sql("""
                        insert into transfer (id, idempotency_key, from_account_number, to_account_number, amount,
                                              currency, status, created_at, completed_at, version)
                        values (:id, :id, '100000000001', '100000000002', 10, 'USD', 'POSTED', :at, :at, 1)
                        """).params(values).update();
        jdbc.sql("""
                        insert into outbox_event (id, type, transfer_id, payload, created_at)
                        values (:id, 'TransferPosted', :id, :payload, :at)
                        """).params(values).update();
    }

    private long stillWaiting() {
        return jdbc.sql("select count(*) from outbox_event where published_at is null")
                .query(Long.class)
                .single();
    }

    @Test
    void sendsWaitingEventsOnceAndOldestFirst() {
        waiting("second", 2);
        waiting("first", 1);
        waiting("third", 3);

        relay.publishWaiting();
        relay.publishWaiting();

        assertThat(sent).containsExactly("first", "second", "third");
        assertThat(stillWaiting()).isZero();
    }

    @Test
    void sendsALongQueueInBatches() {
        for (int i = 0; i <= OutboxRelay.BATCH_SIZE; i++) {
            waiting("event " + i, i);
        }

        relay.publishWaiting();
        assertThat(stillWaiting()).isEqualTo(1);

        relay.publishWaiting();
        assertThat(stillWaiting()).isZero();
        assertThat(sent).hasSize(OutboxRelay.BATCH_SIZE + 1).doesNotHaveDuplicates();
    }

    @Test
    void afterAFailureItContinuesWithTheEventThatFailed() {
        waiting("first", 1);
        waiting("second", 2);
        waiting("third", 3);
        List<String> failOnce = new ArrayList<>(List.of("second"));
        willAnswer(call -> {
                    String payload = payloadOf(call.getArgument(0));
                    if (failOnce.remove(payload)) {
                        throw new IllegalStateException("the receiver is down");
                    }
                    return sent.add(payload);
                })
                .given(publisher)
                .publish(any());

        relay.publishWaiting();
        assertThat(sent).containsExactly("first");
        assertThat(stillWaiting()).isEqualTo(2);

        relay.publishWaiting();
        assertThat(sent).containsExactly("first", "second", "third");
        assertThat(stillWaiting()).isZero();
    }

    /** Like two instances of the service: the second one runs while the first is still sending. */
    @Test
    void aSecondInstanceDoesNotSendTheSameEvents() throws Exception {
        waiting("only one", 1);
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        willAnswer(call -> {
                    sent.add(payloadOf(call.getArgument(0)));
                    sending.countDown();
                    return finish.await(10, TimeUnit.SECONDS);
                })
                .given(publisher)
                .publish(any());

        CompletableFuture<Void> first = CompletableFuture.runAsync(relay::publishWaiting);
        try {
            assertThat(sending.await(10, TimeUnit.SECONDS)).isTrue();
            // Neither sends the event again nor waits for the first instance.
            CompletableFuture.runAsync(relay::publishWaiting).get(5, TimeUnit.SECONDS);
        } finally {
            finish.countDown();
        }
        first.get(10, TimeUnit.SECONDS);

        assertThat(sent).containsExactly("only one");
        assertThat(stillWaiting()).isZero();
    }

    @Test
    void anEventCannotBeSavedOutsideATransaction() {
        assertThatExceptionOfType(IllegalTransactionStateException.class)
                .isThrownBy(() -> outbox.add("TransferPosted", UUID.randomUUID(), Map.of()));
    }
}
