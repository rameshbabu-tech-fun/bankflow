package io.github.rameshbabu.bankflow.transfer.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Something that happened to a transfer and that other services must hear about. It never changes, except
 * that {@link #markPublished} records when it was sent.
 */
@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

    /** An event can be sent more than once; by this id a receiver recognizes one that it already has. */
    @Id
    private UUID id;

    @Column(name = "type", nullable = false, length = 60, updatable = false)
    private String type;

    @Column(name = "transfer_id", nullable = false, updatable = false)
    private UUID transferId;

    @Column(name = "payload", nullable = false, updatable = false, columnDefinition = "text")
    private String payload;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** For JPA only. */
    protected OutboxEvent() {}

    OutboxEvent(String type, UUID transferId, String payload) {
        this.id = UUID.randomUUID();
        this.type = Objects.requireNonNull(type, "type must not be null");
        this.transferId = Objects.requireNonNull(transferId, "transferId must not be null");
        this.payload = Objects.requireNonNull(payload, "payload must not be null");
        this.createdAt = now();
    }

    void markPublished() {
        publishedAt = now();
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS); // what the database keeps
    }

    public UUID getId() {
        return id;
    }

    /** What happened, such as "TransferPosted". */
    public String getType() {
        return type;
    }

    public UUID getTransferId() {
        return transferId;
    }

    /** The details, as JSON. */
    public String getPayload() {
        return payload;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    /** When the event was sent, or null while it is waiting. */
    public Instant getPublishedAt() {
        return publishedAt;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof OutboxEvent other && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    /** Without the payload, which holds account numbers and must not end up in a log. */
    @Override
    public String toString() {
        return "OutboxEvent[id=%s, type=%s, transferId=%s]".formatted(id, type, transferId);
    }
}
