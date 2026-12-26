package io.github.rameshbabu.bankflow.account.statement;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.common.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * One line on an account's statement.
 *
 * <p>The amount is always positive; {@link EntryType} says which way the money went. An entry is
 * history, so it never changes once saved ({@link Immutable @Immutable}): a mistake is corrected
 * with a new entry.
 */
@Entity
@Immutable
@Table(name = "statement_entry")
public class StatementEntry {

    @Id
    private UUID id;

    /** The ledger transaction this entry is one side of; null for entries older than the ledger. */
    @Column(name = "transaction_id")
    private UUID transactionId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private EntryType type;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 19, scale = 4)
    private BigDecimal balanceAfter;

    @Column(name = "description", nullable = false, length = 200)
    private String description;

    @Column(name = "booked_at", nullable = false)
    private Instant bookedAt;

    /** For JPA only. */
    protected StatementEntry() {}

    /** @param transactionId the ledger transaction, or null for an entry older than the ledger */
    public StatementEntry(
            UUID transactionId,
            Account account,
            EntryType type,
            Money amount,
            Money balanceAfter,
            String description,
            Instant bookedAt) {
        this.id = UUID.randomUUID();
        this.transactionId = transactionId;
        this.account = Objects.requireNonNull(account, "account must not be null");
        this.type = Objects.requireNonNull(type, "type must not be null");
        this.amount = inAccountCurrency(amount);
        this.balanceAfter = inAccountCurrency(balanceAfter);
        this.description = Objects.requireNonNull(description, "description must not be null");
        this.bookedAt = Objects.requireNonNull(bookedAt, "bookedAt must not be null");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("amount must be positive, got " + amount);
        }
    }

    private BigDecimal inAccountCurrency(Money money) {
        if (!money.currency().equals(account.getCurrency())) {
            throw new IllegalArgumentException("Account %s is in %s, cannot use %s"
                    .formatted(account.getAccountNumber(), account.getCurrency(), money.currency()));
        }
        return money.amount();
    }

    public UUID getId() {
        return id;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public Account getAccount() {
        return account;
    }

    public EntryType getType() {
        return type;
    }

    public Money getAmount() {
        return new Money(amount, account.getCurrency());
    }

    public Money getBalanceAfter() {
        return new Money(balanceAfter, account.getCurrency());
    }

    public String getDescription() {
        return description;
    }

    public Instant getBookedAt() {
        return bookedAt;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof StatementEntry other && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
