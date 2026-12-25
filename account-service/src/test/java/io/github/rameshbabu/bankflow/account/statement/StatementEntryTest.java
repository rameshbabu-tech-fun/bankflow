package io.github.rameshbabu.bankflow.account.statement;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountType;
import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.common.Money;
import java.time.Instant;
import java.util.Currency;
import org.junit.jupiter.api.Test;

class StatementEntryTest {

    private final Account account = Account.open(
            "100000000001", new Customer("Ada", "Lovelace", "ada@example.com"), AccountType.CHECKING, Money.USD);

    private void create(Money amount) {
        new StatementEntry(null, account, EntryType.DEBIT, amount, usd("10"), "Test", Instant.now());
    }

    @Test
    void amountMustBePositive() {
        assertThatIllegalArgumentException().isThrownBy(() -> create(usd("0")));
        assertThatIllegalArgumentException().isThrownBy(() -> create(usd("-5")));
    }

    @Test
    void amountMustBeInTheAccountsCurrency() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> create(Money.of("5", Currency.getInstance("EUR"))))
                .withMessageContaining("is in USD, cannot use EUR");
    }
}
