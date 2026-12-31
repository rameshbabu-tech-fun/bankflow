package io.github.rameshbabu.bankflow.notification.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.times;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Who gets a message, and how often. With real commits, so it has its own database. */
@SpringBootTest(
        properties =
                "spring.datasource.url=jdbc:h2:mem:notification-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=10000")
class NotificationServiceTest {

    static final String ADA = "100000000001";
    private static final String BOB = "100000000002";

    @Autowired
    private NotificationService service;

    @Autowired
    private NotificationRepository notifications;

    @MockitoBean
    private NotificationSender sender;

    private final UUID event = UUID.randomUUID();

    @BeforeEach
    void startEmpty() {
        notifications.deleteAll();
    }

    @Test
    void savesAndSendsTheMessage() {
        service.notifyOnce(event, ADA, "Hello");

        assertThat(notifications.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getEventId()).isEqualTo(event);
            assertThat(saved.getAccountNumber()).isEqualTo(ADA);
            assertThat(saved.getMessage()).isEqualTo("Hello");
            assertThat(saved.getSentAt()).isNotNull();
            assertThat(saved).hasToString("Notification[eventId=%s, account=****0001]".formatted(event));
            then(sender).should().send(saved);
        });
    }

    @Test
    void aRepeatedEventSendsNothing() {
        service.notifyOnce(event, ADA, "Hello");
        service.notifyOnce(event, ADA, "Hello");

        then(sender).should(times(1)).send(any());
        assertThat(notifications.count()).isEqualTo(1);
    }

    @Test
    void theOtherSideAndTheNextEventGetTheirOwnMessage() {
        service.notifyOnce(event, ADA, "Hello");
        service.notifyOnce(event, BOB, "Hello");
        service.notifyOnce(UUID.randomUUID(), ADA, "Hello");

        then(sender).should(times(3)).send(any());
    }

    @Test
    void aFailedMessageIsNotRememberedSoItCanBeSentLater() {
        willThrow(new IllegalStateException("mail server down")).willDoNothing().given(sender).send(any());

        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> service.notifyOnce(event, ADA, "Hello"));
        assertThat(notifications.count()).isZero();

        service.notifyOnce(event, ADA, "Hello");
        then(sender).should(times(2)).send(any());
        assertThat(notifications.count()).isEqualTo(1);
    }

    /** Like two instances that both have the event: the second one starts while the first is still sending. */
    @Test
    void twoInstancesAtOnceSendTheMessageOnce() throws Exception {
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        willAnswer(call -> {
                    sending.countDown();
                    return finish.await(5, TimeUnit.SECONDS);
                })
                .given(sender)
                .send(any());

        var first = CompletableFuture.runAsync(() -> service.notifyOnce(event, ADA, "Hello"));
        CompletableFuture<Void> second;
        try {
            assertThat(sending.await(5, TimeUnit.SECONDS)).isTrue();
            second = CompletableFuture.runAsync(() -> service.notifyOnce(event, ADA, "Hello"));
            Thread.sleep(300);
            assertThat(second).isNotDone(); // it waits for the first one instead of sending
        } finally {
            finish.countDown();
        }

        first.get(10, TimeUnit.SECONDS);
        assertThat(second)
                .failsWithin(10, TimeUnit.SECONDS)
                .withThrowableOfType(ExecutionException.class)
                .withCauseInstanceOf(DataIntegrityViolationException.class);
        then(sender).should(times(1)).send(any());
        assertThat(notifications.count()).isEqualTo(1);
    }
}
