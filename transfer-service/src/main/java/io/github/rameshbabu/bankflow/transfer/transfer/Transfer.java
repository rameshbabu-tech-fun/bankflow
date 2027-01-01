package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.common.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A request to move money from one account to another.
 *
 * <p>What was asked for (accounts, amount, description) never changes. Only the status does, through
 * {@link #post} or {@link #reject}, and only once: a finished transfer stays finished.
 *
 * <p>The accounts belong to the account-service, so they are known here by number only. Rules that need
 * the accounts themselves, such as enough balance, are checked when the money moves.
 */
@Entity
@Table(name = "transfer")
public class Transfer {

    public static final int MAX_DESCRIPTION_LENGTH = 140;

    /**
     * How long one attempt to move the money may take before another may start. It must be longer than the
     * connect and read timeouts of the ledger call and its sign-in together (1 + 5 + 1 + 2 seconds).
     */
    public static final Duration ATTEMPT_WINDOW = Duration.ofSeconds(10);

    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("\\d{12}");

    @Id
    private UUID id;

    /** Chosen by the client, once per transfer. It is unique, so a repeated request cannot become a second transfer. */
    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false)
    private UUID idempotencyKey;

    /** Who asked for it, and may look it up. Null only for transfers saved before sign-in existed (Day 14). */
    @Column(name = "customer_id", updatable = false)
    private UUID customerId;

    @Column(name = "from_account_number", nullable = false, length = 12, updatable = false)
    private String fromAccountNumber;

    @Column(name = "to_account_number", nullable = false, length = 12, updatable = false)
    private String toAccountNumber;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private Currency currency;

    @Column(name = "description", length = MAX_DESCRIPTION_LENGTH, updatable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TransferStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "rejection_reason", length = 40)
    private RejectionReason rejectionReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** For JPA only. */
    protected Transfer() {}

    private Transfer(
            UUID customerId,
            UUID idempotencyKey,
            String fromAccountNumber,
            String toAccountNumber,
            Money amount,
            String description) {
        this.id = UUID.randomUUID();
        this.customerId = Objects.requireNonNull(customerId, "customerId must not be null");
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey must not be null");
        this.fromAccountNumber = requireAccountNumber(fromAccountNumber, "from");
        this.toAccountNumber = requireAccountNumber(toAccountNumber, "to");
        if (fromAccountNumber.equals(toAccountNumber)) {
            throw new IllegalArgumentException("cannot transfer from account %s to itself".formatted(fromAccountNumber));
        }
        Objects.requireNonNull(amount, "amount must not be null");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("amount must be positive, got " + amount);
        }
        this.amount = amount.amount();
        this.currency = amount.currency();
        this.description = normalizeDescription(description);
        this.status = TransferStatus.PENDING;
        this.createdAt = now();
    }

    /**
     * Creates a new, pending transfer. No money moves yet.
     *
     * @param customerId the customer who asks for it
     * @param idempotencyKey the client's own id for this request, the same when it retries
     * @param description optional; surrounding spaces are removed and a blank text counts as none
     */
    public static Transfer request(
            UUID customerId,
            UUID idempotencyKey,
            String fromAccountNumber,
            String toAccountNumber,
            Money amount,
            String description) {
        return new Transfer(customerId, idempotencyKey, fromAccountNumber, toAccountNumber, amount, description);
    }

    /**
     * Claims the right to ask the ledger to move the money. Only one attempt runs at a time. Otherwise one
     * could be told "insufficient funds" while another, just after a deposit, moves the money, and the
     * transfer would end as REJECTED although it was paid.
     *
     * @return false if an earlier attempt may still be running
     */
    boolean startAttempt(Instant now) {
        if (status != TransferStatus.PENDING) {
            throw new TransferStateException("Cannot process transfer %s because it is %s".formatted(id, status));
        }
        if (lastAttemptAt != null && now.isBefore(lastAttemptAt.plus(ATTEMPT_WINDOW))) {
            return false;
        }
        lastAttemptAt = now.truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    /** Whether a request asks for exactly this transfer. */
    boolean matches(String fromAccountNumber, String toAccountNumber, Money amount, String description) {
        return this.fromAccountNumber.equals(fromAccountNumber)
                && this.toAccountNumber.equals(toAccountNumber)
                && getAmount().equals(amount)
                && Objects.equals(this.description, normalizeDescription(description));
    }

    /** Marks the transfer as done: the money has moved. */
    public void post() {
        complete(TransferStatus.POSTED, "post");
    }

    /** Refuses the transfer: no money moves. */
    public void reject(RejectionReason reason) {
        Objects.requireNonNull(reason, "reason must not be null");
        complete(TransferStatus.REJECTED, "reject");
        rejectionReason = reason;
    }

    private void complete(TransferStatus finalStatus, String action) {
        if (status != TransferStatus.PENDING) {
            throw new TransferStateException("Cannot %s transfer %s because it is %s".formatted(action, id, status));
        }
        status = finalStatus;
        completedAt = now();
    }

    /** The database keeps microseconds; cutting the rest off here makes a repeated answer identical. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static String requireAccountNumber(String number, String side) {
        if (number == null || !ACCOUNT_NUMBER.matcher(number).matches()) {
            throw new IllegalArgumentException("%s account number must be 12 digits, got %s".formatted(side, number));
        }
        return number;
    }

    private static String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String text = description.strip();
        if (text.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("description must be at most %d characters, got %d"
                    .formatted(MAX_DESCRIPTION_LENGTH, text.length()));
        }
        return text;
    }

    public UUID getId() {
        return id;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    /** The customer who asked for it, or null when that is not known. */
    public UUID getCustomerId() {
        return customerId;
    }

    public String getFromAccountNumber() {
        return fromAccountNumber;
    }

    public String getToAccountNumber() {
        return toAccountNumber;
    }

    public Money getAmount() {
        return new Money(amount, currency);
    }

    /** The customer's own note, or null when there is none. */
    public String getDescription() {
        return description;
    }

    public TransferStatus getStatus() {
        return status;
    }

    /** Why the transfer was refused, or null unless it is REJECTED. */
    public RejectionReason getRejectionReason() {
        return rejectionReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    /** When the transfer was posted or rejected, or null while it is PENDING. */
    public Instant getCompletedAt() {
        return completedAt;
    }

    public long getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof Transfer other && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    @Override
    public String toString() {
        return "Transfer[id=%s, status=%s]".formatted(id, status);
    }
}
