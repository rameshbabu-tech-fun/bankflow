package io.github.rameshbabu.bankflow.notification.message;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** A message that was sent to the owner of an account because of one event. It never changes. */
@Entity
@Immutable
@Table(name = "notification")
public class Notification {

    @Id
    private UUID id;

    /** Together with the account number it is unique, so a repeated event sends nothing. */
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "account_number", nullable = false, length = 12)
    private String accountNumber;

    @Column(name = "message", nullable = false, length = 200)
    private String message;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    /** For JPA only. */
    protected Notification() {}

    Notification(UUID eventId, String accountNumber, String message) {
        this.id = UUID.randomUUID();
        this.eventId = Objects.requireNonNull(eventId, "eventId must not be null");
        this.accountNumber = Objects.requireNonNull(accountNumber, "accountNumber must not be null");
        this.message = Objects.requireNonNull(message, "message must not be null");
        this.sentAt = Instant.now().truncatedTo(ChronoUnit.MICROS); // what the database keeps
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public String getMessage() {
        return message;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof Notification other && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    /** Without the full account number, which must not end up in a log. */
    @Override
    public String toString() {
        return "Notification[eventId=%s, account=%s]".formatted(eventId, MaskedAccount.of(accountNumber));
    }
}
