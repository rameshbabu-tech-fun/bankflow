package io.github.rameshbabu.bankflow.account.account;

import io.github.rameshbabu.bankflow.account.customer.Customer;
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
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A customer's bank account.
 *
 * <p>The balance can only change through {@link #deposit} and {@link #withdraw}, which enforce
 * the business rules (positive amounts, same currency, no overdraft, account must be active).
 * There is deliberately no {@code setBalance}.
 *
 * <p>{@link Version @Version} gives optimistic locking: if two requests load the same account
 * and both try to save, the second one fails instead of silently overwriting the first.
 */
@Entity
@Table(name = "account")
public class Account {

    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("\\d{12}");

    @Id
    private UUID id;

    @Column(name = "account_number", nullable = false, length = 12, unique = true, updatable = false)
    private String accountNumber;

    /** LAZY so that loading an account does not also load its customer unless asked for. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false)
    private Customer customer;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20, updatable = false)
    private AccountType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AccountStatus status;

    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private Currency currency;

    @Column(name = "balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** For JPA only. */
    protected Account() {}

    private Account(String accountNumber, Customer customer, AccountType type, Currency currency) {
        if (accountNumber == null || !ACCOUNT_NUMBER.matcher(accountNumber).matches()) {
            throw new IllegalArgumentException("account number must be 12 digits, got " + accountNumber);
        }
        this.id = UUID.randomUUID();
        this.accountNumber = accountNumber;
        this.customer = Objects.requireNonNull(customer, "customer must not be null");
        this.type = Objects.requireNonNull(type, "type must not be null");
        this.currency = Objects.requireNonNull(currency, "currency must not be null");
        this.balance = Money.zero(currency).amount();
        this.status = AccountStatus.ACTIVE;
        this.openedAt = Instant.now();
    }

    /** Opens a new, active account with a zero balance. */
    public static Account open(String accountNumber, Customer customer, AccountType type, Currency currency) {
        return new Account(accountNumber, customer, type, currency);
    }

    public Money getBalance() {
        return new Money(balance.stripTrailingZeros(), currency);
    }

    public void deposit(Money amount) {
        requirePositiveSameCurrency(amount);
        requireStatus(AccountStatus.ACTIVE, "deposit to");
        balance = getBalance().plus(amount).amount();
    }

    public void withdraw(Money amount) {
        requirePositiveSameCurrency(amount);
        requireStatus(AccountStatus.ACTIVE, "withdraw from");
        Money current = getBalance();
        if (amount.isGreaterThan(current)) {
            throw new InsufficientFundsException(accountNumber, current, amount);
        }
        balance = current.minus(amount).amount();
    }

    public void freeze() {
        requireStatus(AccountStatus.ACTIVE, "freeze");
        status = AccountStatus.FROZEN;
    }

    public void unfreeze() {
        requireStatus(AccountStatus.FROZEN, "unfreeze");
        status = AccountStatus.ACTIVE;
    }

    /** Closes the account for good. The balance must be zero first. */
    public void close() {
        if (status == AccountStatus.CLOSED) {
            throw new AccountStateException("Account %s is already closed".formatted(accountNumber));
        }
        if (!getBalance().isZero()) {
            throw new AccountStateException(
                    "Account %s still holds %s; it must be zero to close".formatted(accountNumber, getBalance()));
        }
        status = AccountStatus.CLOSED;
    }

    private void requirePositiveSameCurrency(Money amount) {
        Objects.requireNonNull(amount, "amount must not be null");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("amount must be positive, got " + amount);
        }
        // Money.plus/minus also check this, but failing early gives a clearer message.
        if (!amount.currency().equals(currency)) {
            throw new IllegalArgumentException(
                    "Account %s is in %s, cannot use %s".formatted(accountNumber, currency, amount.currency()));
        }
    }

    private void requireStatus(AccountStatus required, String action) {
        if (status != required) {
            throw new AccountStateException(
                    "Cannot %s account %s because it is %s".formatted(action, accountNumber, status));
        }
    }

    public UUID getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public Customer getCustomer() {
        return customer;
    }

    public AccountType getType() {
        return type;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Currency getCurrency() {
        return currency;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public long getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof Account other && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    @Override
    public String toString() {
        return "Account[number=%s, type=%s, status=%s]".formatted(accountNumber, type, status);
    }
}
