package io.github.rameshbabu.bankflow.account.ledger;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.statement.EntryType;
import io.github.rameshbabu.bankflow.account.statement.StatementEntry;
import io.github.rameshbabu.bankflow.common.CurrencyMismatchException;
import io.github.rameshbabu.bankflow.common.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * One movement of money, the "header" that ties its entries together.
 *
 * <p>In a double-entry ledger money never appears or disappears: what leaves one account arrives in
 * another. {@link #move} is the only way to create entries, and it always creates both sides with the
 * same amount, so debits and credits cannot get out of balance. Like its entries, a transaction is
 * history and never changes.
 */
@Entity
@Immutable
@Table(name = "ledger_transaction")
public class LedgerTransaction {

    public static final int MAX_DESCRIPTION_LENGTH = 140;

    @Id
    private UUID id;

    @Column(name = "description", length = MAX_DESCRIPTION_LENGTH)
    private String description;

    @Column(name = "booked_at", nullable = false)
    private Instant bookedAt;

    /** For JPA only. */
    protected LedgerTransaction() {}

    /** @param description optional; a blank text counts as none */
    LedgerTransaction(String description, Instant bookedAt) {
        this.id = UUID.randomUUID();
        this.description = description == null || description.isBlank() ? null : description.strip();
        this.bookedAt = Objects.requireNonNull(bookedAt, "bookedAt must not be null");
    }

    /**
     * Takes the amount from one account, adds it to the other, and returns the two entries that record it,
     * the debit first. The accounts enforce their own rules; if one of them refuses, the caller must roll back.
     */
    List<StatementEntry> move(Account from, Account to, Money amount) {
        if (from.equals(to)) {
            throw new IllegalArgumentException("cannot move money from account %s to itself"
                    .formatted(from.getAccountNumber()));
        }
        requireCurrency(from, amount);
        requireCurrency(to, amount);

        from.withdraw(amount);
        to.deposit(amount);
        return List.of(
                entry(from, EntryType.DEBIT, amount, "Transfer to " + to.getAccountNumber()),
                entry(to, EntryType.CREDIT, amount, "Transfer from " + from.getAccountNumber()));
    }

    private StatementEntry entry(Account account, EntryType type, Money amount, String defaultDescription) {
        return new StatementEntry(
                id,
                account,
                type,
                amount,
                account.getBalance(),
                description == null ? defaultDescription : description,
                bookedAt);
    }

    private static void requireCurrency(Account account, Money amount) {
        if (!account.getCurrency().equals(amount.currency())) {
            throw new CurrencyMismatchException(account.getCurrency(), amount.currency());
        }
    }

    public UUID getId() {
        return id;
    }

    /** The customer's own note, or null when there is none. */
    public String getDescription() {
        return description;
    }

    public Instant getBookedAt() {
        return bookedAt;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof LedgerTransaction other && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
