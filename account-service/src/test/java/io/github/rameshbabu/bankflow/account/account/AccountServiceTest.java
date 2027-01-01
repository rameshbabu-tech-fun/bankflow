package io.github.rameshbabu.bankflow.account.account;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.account.customer.CustomerNotFoundException;
import io.github.rameshbabu.bankflow.account.customer.CustomerRepository;
import io.github.rameshbabu.bankflow.common.Money;
import io.github.rameshbabu.bankflow.web.Caller;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests of the use cases with the repositories mocked. No Spring, no database. */
@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final Caller ADMIN = new Caller(null, true);

    private static final String NUMBER = "100000000001";
    private static final UUID NOBODY = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @Mock
    private AccountRepository accounts;

    @Mock
    private CustomerRepository customers;

    @Mock
    private AccountNumberGenerator accountNumbers;

    @InjectMocks
    private AccountService service;

    private final Customer ada = new Customer("Ada", "Lovelace", "ada@example.com");

    private Account existingAccount() {
        Account account = Account.open(NUMBER, ada, AccountType.CHECKING, Money.USD);
        given(accounts.findByAccountNumber(NUMBER)).willReturn(Optional.of(account));
        return account;
    }

    private OpenAccountRequest savingsFor(UUID customerId) {
        return new OpenAccountRequest(customerId, AccountType.SAVINGS, Money.USD);
    }

    @Test
    void opensAnActiveEmptyAccountForTheCustomer() {
        given(customers.findById(ada.getId())).willReturn(Optional.of(ada));
        given(accountNumbers.next()).willReturn(NUMBER);
        given(accounts.save(any())).will(returnsFirstArg());

        AccountResponse opened = service.open(ADMIN, savingsFor(ada.getId()));

        assertThat(opened.accountNumber()).isEqualTo(NUMBER);
        assertThat(opened.customerId()).isEqualTo(ada.getId());
        assertThat(opened.type()).isEqualTo(AccountType.SAVINGS);
        assertThat(opened.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(opened.balance()).isZero();
        assertThat(opened.currency()).isEqualTo("USD");
    }

    @Test
    void picksAnotherNumberWhenTheFirstIsTaken() {
        given(customers.findById(ada.getId())).willReturn(Optional.of(ada));
        given(accountNumbers.next()).willReturn(NUMBER, "100000000002");
        given(accounts.existsByAccountNumber(NUMBER)).willReturn(true);
        given(accounts.existsByAccountNumber("100000000002")).willReturn(false);
        given(accounts.save(any())).will(returnsFirstArg());

        assertThat(service.open(ADMIN, savingsFor(ada.getId())).accountNumber()).isEqualTo("100000000002");
    }

    @Test
    void doesNotOpenAnAccountForAnUnknownCustomer() {
        given(customers.findById(NOBODY)).willReturn(Optional.empty());

        assertThatExceptionOfType(CustomerNotFoundException.class)
                .isThrownBy(() -> service.open(ADMIN, savingsFor(NOBODY)))
                .withMessageContaining(NOBODY.toString());
        then(accounts).should(never()).save(any());
    }

    @Test
    void showsAnAccountWithItsBalance() {
        existingAccount().deposit(usd("25.50"));

        assertThat(service.get(ADMIN, NUMBER).balance()).isEqualByComparingTo("25.50");
    }

    @Test
    void unknownAccountIsReportedByEveryUseCase() {
        given(accounts.findByAccountNumber(NUMBER)).willReturn(Optional.empty());

        assertThatExceptionOfType(AccountNotFoundException.class)
                .isThrownBy(() -> service.get(ADMIN, NUMBER))
                .withMessageContaining(NUMBER);
        assertThatExceptionOfType(AccountNotFoundException.class).isThrownBy(() -> service.freeze(ADMIN, NUMBER));
        assertThatExceptionOfType(AccountNotFoundException.class).isThrownBy(() -> service.unfreeze(ADMIN, NUMBER));
        assertThatExceptionOfType(AccountNotFoundException.class).isThrownBy(() -> service.close(ADMIN, NUMBER));
    }

    @Test
    void listsACustomersAccounts() {
        given(customers.existsById(ada.getId())).willReturn(true);
        given(accounts.findByCustomerIdOrderByOpenedAtAsc(ada.getId()))
                .willReturn(List.of(
                        Account.open(NUMBER, ada, AccountType.CHECKING, Money.USD),
                        Account.open("100000000002", ada, AccountType.SAVINGS, Money.USD)));

        assertThat(service.listForCustomer(ADMIN, ada.getId()))
                .extracting(AccountResponse::accountNumber)
                .containsExactly(NUMBER, "100000000002");
    }

    @Test
    void customerWithoutAccountsGetsAnEmptyListButAnUnknownCustomerIsAnError() {
        given(customers.existsById(ada.getId())).willReturn(true);
        given(customers.existsById(NOBODY)).willReturn(false);
        given(accounts.findByCustomerIdOrderByOpenedAtAsc(ada.getId())).willReturn(List.of());

        assertThat(service.listForCustomer(ADMIN, ada.getId())).isEmpty();
        assertThatExceptionOfType(CustomerNotFoundException.class)
                .isThrownBy(() -> service.listForCustomer(ADMIN, NOBODY));
    }

    @Test
    void freezesUnfreezesAndClosesTheLoadedAccount() {
        Account account = existingAccount();

        assertThat(service.freeze(ADMIN, NUMBER).status()).isEqualTo(AccountStatus.FROZEN);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.FROZEN);
        assertThat(service.unfreeze(ADMIN, NUMBER).status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(service.close(ADMIN, NUMBER).status()).isEqualTo(AccountStatus.CLOSED);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.CLOSED);
    }

    @Test
    void passesOnTheAccountsRefusalAndLeavesItUnchanged() {
        Account account = existingAccount();
        account.deposit(usd("1"));

        assertThatExceptionOfType(AccountStateException.class).isThrownBy(() -> service.close(ADMIN, NUMBER));
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }
}
