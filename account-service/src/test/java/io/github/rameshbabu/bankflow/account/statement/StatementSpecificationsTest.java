package io.github.rameshbabu.bankflow.account.statement;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rameshbabu.bankflow.account.RepositoryTest;
import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountRepository;
import io.github.rameshbabu.bankflow.account.account.AccountType;
import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.account.customer.CustomerRepository;
import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Each filter against the real schema, with entries placed exactly on the limits. */
@RepositoryTest
class StatementSpecificationsTest {

    @Autowired
    private StatementEntryRepository entries;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private CustomerRepository customers;

    private Account account;

    @BeforeEach
    void setUp() {
        Customer ada = customers.save(new Customer("Ada", "Lovelace", "ada@example.com"));
        account = accounts.save(Account.open("100000000001", ada, AccountType.CHECKING, Money.USD));
        Account other = accounts.save(Account.open("100000000002", ada, AccountType.SAVINGS, Money.USD));
        entries.saveAllAndFlush(List.of(
                entry(account, EntryType.CREDIT, "100.00", "december", "2025-12-31T23:59:59.999Z"),
                entry(account, EntryType.CREDIT, "50.00", "first of january", "2026-01-01T00:00:00Z"),
                entry(account, EntryType.DEBIT, "20.00", "last of january", "2026-01-31T23:59:59.999Z"),
                entry(account, EntryType.DEBIT, "20.01", "february", "2026-02-01T00:00:00Z"),
                entry(other, EntryType.CREDIT, "50.00", "other account", "2026-01-15T12:00:00Z")));
    }

    private static StatementEntry entry(
            Account account, EntryType type, String amount, String description, String bookedAt) {
        return new StatementEntry(null, account, type, usd(amount), usd("0"), description, Instant.parse(bookedAt));
    }

    private List<String> find(LocalDate from, LocalDate to, EntryType type, String min, String max) {
        StatementQuery query = new StatementQuery(
                from,
                to,
                type,
                min == null ? null : new BigDecimal(min),
                max == null ? null : new BigDecimal(max),
                null,
                null);
        return entries.findAll(StatementSpecifications.matching(account.getId(), query)).stream()
                .map(StatementEntry::getDescription)
                .toList();
    }

    @Test
    void withoutFiltersFindsOnlyThisAccountsEntries() {
        assertThat(find(null, null, null, null, null))
                .containsExactlyInAnyOrder("december", "first of january", "last of january", "february");
    }

    @Test
    void dateRangeIncludesBothDaysInFull() {
        assertThat(find(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), null, null, null))
                .containsExactlyInAnyOrder("first of january", "last of january");
    }

    @Test
    void dateRangeCanBeOpenOnEitherSide() {
        assertThat(find(LocalDate.of(2026, 2, 1), null, null, null, null)).containsExactly("february");
        assertThat(find(null, LocalDate.of(2025, 12, 31), null, null, null)).containsExactly("december");
    }

    @Test
    void filtersByType() {
        assertThat(find(null, null, EntryType.DEBIT, null, null))
                .containsExactlyInAnyOrder("last of january", "february");
    }

    @Test
    void amountLimitsAreInclusive() {
        assertThat(find(null, null, null, "20.01", "50"))
                .containsExactlyInAnyOrder("first of january", "february");
    }

    @Test
    void combinesAllFilters() {
        assertThat(find(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 28), EntryType.DEBIT, "20.01", "100"))
                .containsExactly("february");
    }
}
