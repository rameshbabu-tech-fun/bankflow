package io.github.rameshbabu.bankflow.account.ledger;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.tuple;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountStateException;
import io.github.rameshbabu.bankflow.account.account.AccountType;
import io.github.rameshbabu.bankflow.account.account.InsufficientFundsException;
import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.account.statement.EntryType;
import io.github.rameshbabu.bankflow.account.statement.StatementEntry;
import io.github.rameshbabu.bankflow.common.CurrencyMismatchException;
import io.github.rameshbabu.bankflow.common.Money;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The double-entry rules, without Spring or a database. */
class LedgerTransactionTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:00Z");
    private static final Currency EUR = Currency.getInstance("EUR");

    private final Customer ada = new Customer("Ada", "Lovelace", "ada@example.com");
    private final Account from = Account.open("100000000001", ada, AccountType.CHECKING, Money.USD);
    private final Account to = Account.open("100000000002", ada, AccountType.SAVINGS, Money.USD);
    private final LedgerTransaction transaction = new LedgerTransaction(UUID.randomUUID(), null, NOW);

    LedgerTransactionTest() {
        from.deposit(usd("100"));
    }

    @Test
    void writesADebitAndACreditOfTheSameAmount() {
        List<StatementEntry> entries = transaction.move(from, to, usd("30.25"));

        assertThat(entries)
                .extracting(StatementEntry::getType, StatementEntry::getAmount, StatementEntry::getBalanceAfter)
                .containsExactly(
                        tuple(EntryType.DEBIT, usd("30.25"), usd("69.75")),
                        tuple(EntryType.CREDIT, usd("30.25"), usd("30.25")));
        assertThat(entries).allSatisfy(entry -> {
            assertThat(entry.getTransactionId()).isEqualTo(transaction.getId());
            assertThat(entry.getBookedAt()).isEqualTo(NOW);
        });
        assertThat(from.getBalance()).isEqualTo(usd("69.75"));
        assertThat(to.getBalance()).isEqualTo(usd("30.25"));
    }

    @Test
    void theWholeBalanceCanMoveButNotACentMore() {
        assertThatExceptionOfType(InsufficientFundsException.class)
                .isThrownBy(() -> transaction.move(from, to, usd("100.01")));
        assertThat(from.getBalance()).isEqualTo(usd("100"));
        assertThat(to.getBalance()).isEqualTo(usd("0"));

        transaction.move(from, to, usd("100"));
        assertThat(from.getBalance()).isEqualTo(usd("0"));
    }

    @Test
    void entriesNameTheOtherAccountUnlessThereIsADescription() {
        assertThat(transaction.move(from, to, usd("1")))
                .extracting(StatementEntry::getDescription)
                .containsExactly("Transfer to 100000000002", "Transfer from 100000000001");
        assertThat(new LedgerTransaction(UUID.randomUUID(), "  ", NOW).getDescription()).isNull();
        assertThat(new LedgerTransaction(UUID.randomUUID(), " Rent ", NOW).move(from, to, usd("1")))
                .extracting(StatementEntry::getDescription)
                .containsOnly("Rent");
    }

    @Test
    void neitherAccountMayBeFrozen() {
        to.freeze();
        assertThatExceptionOfType(AccountStateException.class)
                .isThrownBy(() -> transaction.move(from, to, usd("1")))
                .withMessageContaining(to.getAccountNumber());

        to.unfreeze();
        from.freeze();
        assertThatExceptionOfType(AccountStateException.class)
                .isThrownBy(() -> transaction.move(from, to, usd("1")))
                .withMessageContaining(from.getAccountNumber());
    }

    @Test
    void bothAccountsAndTheAmountMustShareOneCurrency() {
        Account euros = Account.open("100000000003", ada, AccountType.CHECKING, EUR);

        assertThatExceptionOfType(CurrencyMismatchException.class)
                .isThrownBy(() -> transaction.move(from, euros, usd("1")));
        assertThatExceptionOfType(CurrencyMismatchException.class)
                .isThrownBy(() -> transaction.move(from, to, Money.of("1", EUR)));
        assertThat(from.getBalance()).isEqualTo(usd("100"));
    }

    @Test
    void refusesTheSameAccountTwiceAndAmountsThatAreNotPositive() {
        assertThatIllegalArgumentException().isThrownBy(() -> transaction.move(from, from, usd("1")));
        assertThatIllegalArgumentException().isThrownBy(() -> transaction.move(from, to, usd("0")));
        assertThatIllegalArgumentException().isThrownBy(() -> transaction.move(from, to, usd("-1")));
    }
}
