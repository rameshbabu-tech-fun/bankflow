package io.github.rameshbabu.bankflow.account.statement;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rameshbabu.bankflow.account.SignedIn;
import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountRepository;
import io.github.rameshbabu.bankflow.common.Money;
import io.github.rameshbabu.bankflow.web.Caller;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Statements end to end, using the demo data. Rolled back after each test. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@SignedIn(role = "ADMIN")
class StatementApiTest {

    private static final Caller ADMIN = new Caller(null, true);

    private static final String STATEMENT = "/api/v1/accounts/100000000001/statement";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StatementService service;

    @Autowired
    private StatementEntryRepository entries;

    @Autowired
    private AccountRepository accounts;

    @Test
    void pagesThroughTheStatementNewestFirst() throws Exception {
        mockMvc.perform(get(STATEMENT + "?size=3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountNumber").value("100000000001"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.entries[*].description")
                        .value(contains("Car repair", "Rent February", "Salary February")))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(2500.00))
                .andExpect(jsonPath("$.totalEntries").value(8))
                .andExpect(jsonPath("$.totalPages").value(3));
        mockMvc.perform(get(STATEMENT + "?size=3&page=2"))
                .andExpect(jsonPath("$.entries[*].description").value(contains("Salary January", "Opening deposit")));
        mockMvc.perform(get(STATEMENT + "?size=3&page=3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries").isEmpty())
                .andExpect(jsonPath("$.totalEntries").value(8));
    }

    @Test
    void totalsCountOnlyTheFilteredEntries() throws Exception {
        mockMvc.perform(get(STATEMENT + "?from=2026-01-01&to=2026-01-31&type=DEBIT&size=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[*].description").value(contains("Groceries")))
                .andExpect(jsonPath("$.totalEntries").value(2));
    }

    @Test
    void entriesBookedAtTheSameInstantAppearOnExactlyOnePage() {
        Account account = accounts.findByAccountNumber("100000000002").orElseThrow();
        Instant sameInstant = Instant.parse("2026-03-01T12:00:00Z");
        entries.saveAllAndFlush(IntStream.range(0, 7)
                .mapToObj(i -> new StatementEntry(
                        null, account, EntryType.CREDIT, usd("1"), usd("1"), "Entry " + i, sameInstant))
                .toList());

        List<UUID> seen = new ArrayList<>();
        for (int page = 0; page < 5; page++) {
            service.find(ADMIN, "100000000002", new StatementQuery(null, null, null, null, null, page, 2))
                    .entries()
                    .forEach(entry -> seen.add(entry.id()));
        }

        assertThat(seen).hasSize(9); // 7 new and 2 demo entries
        assertThat(new HashSet<>(seen)).hasSize(9);
    }

    @Test
    void demoStatementsAddUpToTheAccountBalances() {
        for (String number : List.of("100000000001", "100000000002", "100000000003")) {
            Money balance = usd("0");
            for (StatementResponse.Entry entry : service.find(
                            ADMIN, number, new StatementQuery(null, null, null, null, null, 0, 100))
                    .entries()
                    .reversed()) {
                Money amount = new Money(entry.amount(), Money.USD);
                balance = entry.type() == EntryType.CREDIT ? balance.plus(amount) : balance.minus(amount);
                assertThat(balance.amount()).as(entry.description()).isEqualTo(entry.balanceAfter());
            }
            assertThat(balance).isEqualTo(accounts.findByAccountNumber(number).orElseThrow().getBalance());
        }
    }

    @Test
    void unknownAccountIsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/999999999999/statement")).andExpect(status().isNotFound());
    }
}
