package io.github.rameshbabu.bankflow.account.account;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.github.rameshbabu.bankflow.account.RepositoryTest;
import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.account.customer.CustomerRepository;
import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.util.Currency;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@RepositoryTest
class AccountRepositoryTest {

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private TestEntityManager em;

    private Customer ada;

    @BeforeEach
    void setUp() {
        ada = customers.saveAndFlush(new Customer("Ada", "Lovelace", "ada@example.com"));
    }

    private Account open(String number, AccountType type) {
        return accounts.saveAndFlush(Account.open(number, ada, type, Money.USD));
    }

    @Test
    void savesAndLoadsAnAccountWithItsMoney() {
        Account account = Account.open("100000000001", ada, AccountType.CHECKING, Money.USD);
        account.deposit(usd("1234.56"));
        accounts.saveAndFlush(account);
        em.clear();

        Account loaded = accounts.findByAccountNumber("100000000001").orElseThrow();

        assertThat(loaded.getBalance()).isEqualTo(usd("1234.56"));
        assertThat(loaded.getType()).isEqualTo(AccountType.CHECKING);
        assertThat(loaded.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(loaded.getCurrency()).isEqualTo(Money.USD);
    }

    @Test
    void customerIsLazyUnlessTheEntityGraphQueryIsUsed() {
        open("100000000001", AccountType.CHECKING);
        em.clear();

        Account plain = accounts.findByAccountNumber("100000000001").orElseThrow();
        assertThat(Hibernate.isInitialized(plain.getCustomer())).isFalse();
        em.clear();

        Account withCustomer = accounts.findWithCustomerByAccountNumber("100000000001").orElseThrow();
        assertThat(Hibernate.isInitialized(withCustomer.getCustomer())).isTrue();
        assertThat(withCustomer.getCustomer().getEmail()).isEqualTo("ada@example.com");
    }

    @Test
    void findsACustomersAccountsByStatus() {
        open("100000000001", AccountType.CHECKING);
        Account savings = open("100000000002", AccountType.SAVINGS);
        savings.freeze();
        accounts.saveAndFlush(savings);

        assertThat(accounts.findByCustomerIdOrderByOpenedAtAsc(ada.getId()))
                .extracting(Account::getAccountNumber)
                .containsExactlyInAnyOrder("100000000001", "100000000002");
        assertThat(accounts.findByCustomerIdAndStatus(ada.getId(), AccountStatus.FROZEN))
                .extracting(Account::getAccountNumber)
                .containsExactly("100000000002");
    }

    @Test
    void totalBalanceSumsOpenAccountsInOneCurrency() {
        Account checking = Account.open("100000000001", ada, AccountType.CHECKING, Money.USD);
        checking.deposit(usd("100.10"));
        Account savings = Account.open("100000000002", ada, AccountType.SAVINGS, Money.USD);
        savings.deposit(usd("900.15"));
        Account euro = Account.open("100000000003", ada, AccountType.SAVINGS, Currency.getInstance("EUR"));
        euro.deposit(Money.of("50", Currency.getInstance("EUR")));
        Account closed = Account.open("100000000004", ada, AccountType.CHECKING, Money.USD);
        closed.close();
        accounts.saveAllAndFlush(java.util.List.of(checking, savings, euro, closed));

        assertThat(accounts.totalBalance(ada.getId(), Money.USD)).isEqualByComparingTo("1000.25");
        assertThat(accounts.totalBalance(java.util.UUID.randomUUID(), Money.USD))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void accountNumberMustBeUnique() {
        open("100000000001", AccountType.CHECKING);
        assertThat(accounts.existsByAccountNumber("100000000001")).isTrue();

        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> open("100000000001", AccountType.SAVINGS));
    }

    @Test
    void versionIncreasesOnEveryUpdate() {
        Account account = open("100000000001", AccountType.CHECKING);
        assertThat(account.getVersion()).isZero();

        account.deposit(usd("10"));
        accounts.saveAndFlush(account);

        assertThat(account.getVersion()).isEqualTo(1);
    }

    @Test
    void staleUpdateIsRejectedByOptimisticLocking() {
        Account account = open("100000000001", AccountType.CHECKING);
        em.clear();

        // Two "requests" read the same account at version 0.
        Account first = accounts.findById(account.getId()).orElseThrow();
        em.detach(first);
        Account second = accounts.findById(account.getId()).orElseThrow();

        // The second one saves first: version becomes 1.
        second.deposit(usd("100"));
        accounts.saveAndFlush(second);

        // The first one still holds version 0, so its save must fail rather than overwrite.
        first.deposit(usd("5"));
        assertThatExceptionOfType(ObjectOptimisticLockingFailureException.class)
                .isThrownBy(() -> accounts.saveAndFlush(first));
    }
}
