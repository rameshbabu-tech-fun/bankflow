package io.github.rameshbabu.bankflow.account.account;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.common.Money;
import java.util.Currency;
import org.junit.jupiter.api.Test;

/** Plain unit tests of the account's business rules. No Spring, no database. */
class AccountTest {

    private final Customer customer = new Customer("Ada", "Lovelace", "ada@example.com");

    private Account newAccount() {
        return Account.open("100000000001", customer, AccountType.CHECKING, Money.USD);
    }

    @Test
    void opensActiveWithZeroBalance() {
        Account account = newAccount();

        assertThat(account.getId()).isNotNull();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getBalance()).isEqualTo(usd("0"));
        assertThat(account.getCustomer()).isSameAs(customer);
    }

    @Test
    void rejectsAccountNumberThatIsNotTwelveDigits() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Account.open("12345", customer, AccountType.SAVINGS, Money.USD));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Account.open("10000000000A", customer, AccountType.SAVINGS, Money.USD));
    }

    @Test
    void depositAndWithdrawChangeTheBalance() {
        Account account = newAccount();

        account.deposit(usd("100.50"));
        account.withdraw(usd("40.25"));

        assertThat(account.getBalance()).isEqualTo(usd("60.25"));
    }

    @Test
    void cannotWithdrawMoreThanTheBalance() {
        Account account = newAccount();
        account.deposit(usd("10"));

        assertThatExceptionOfType(InsufficientFundsException.class)
                .isThrownBy(() -> account.withdraw(usd("10.01")))
                .withMessageContaining("100000000001");
        assertThat(account.getBalance()).isEqualTo(usd("10"));
    }

    @Test
    void rejectsZeroNegativeAndForeignCurrencyAmounts() {
        Account account = newAccount();

        assertThatIllegalArgumentException().isThrownBy(() -> account.deposit(usd("0")));
        assertThatIllegalArgumentException().isThrownBy(() -> account.deposit(usd("-5")));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> account.deposit(Money.of("5", Currency.getInstance("EUR"))));
    }

    @Test
    void frozenAccountRejectsMoneyMovementUntilUnfrozen() {
        Account account = newAccount();
        account.deposit(usd("50"));
        account.freeze();

        assertThatExceptionOfType(AccountStateException.class).isThrownBy(() -> account.deposit(usd("1")));
        assertThatExceptionOfType(AccountStateException.class).isThrownBy(() -> account.withdraw(usd("1")));

        account.unfreeze();
        account.withdraw(usd("50"));
        assertThat(account.getBalance().isZero()).isTrue();
    }

    @Test
    void closesOnlyWithZeroBalanceAndNeverReopens() {
        Account account = newAccount();
        account.deposit(usd("1"));

        assertThatExceptionOfType(AccountStateException.class)
                .isThrownBy(account::close)
                .withMessageContaining("must be zero");

        account.withdraw(usd("1"));
        account.close();

        assertThat(account.getStatus()).isEqualTo(AccountStatus.CLOSED);
        assertThatExceptionOfType(AccountStateException.class).isThrownBy(account::close);
        assertThatExceptionOfType(AccountStateException.class).isThrownBy(account::freeze);
        assertThatExceptionOfType(AccountStateException.class).isThrownBy(() -> account.deposit(usd("1")));
    }
}
