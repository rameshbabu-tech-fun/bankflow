package io.github.rameshbabu.bankflow.account.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.rameshbabu.bankflow.account.SignedIn;
import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The ledger end to end with real commits and rollbacks, so it has its own database. Each test starts
 * from 100 USD in A and 50 USD in B.
 */
@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:ledger-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
@AutoConfigureMockMvc
@SignedIn(role = "SERVICE")
class LedgerApiTest {

    private static final String A = "100000000001";
    private static final String B = "100000000002";
    private static final String FROZEN = "100000000003";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LedgerService service;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void resetAccounts() {
        jdbc.sql("delete from statement_entry").update();
        jdbc.sql("delete from ledger_transaction").update();
        jdbc.sql("update account set balance = 100, currency = 'USD' where account_number = ?").param(A).update();
        jdbc.sql("update account set balance = 50, currency = 'USD' where account_number = ?").param(B).update();
    }

    private ResultActions transfer(String from, String to, String amount, String currency) throws Exception {
        return transfer(UUID.randomUUID(), from, to, amount, currency);
    }

    private ResultActions transfer(UUID key, String from, String to, String amount, String currency)
            throws Exception {
        return mockMvc.perform(post("/api/v1/ledger/transfers")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountNumber": "%s", "toAccountNumber": "%s", "amount": %s, "currency": "%s"}
                        """.formatted(from, to, amount, currency)));
    }

    private BigDecimal balance(String number) {
        return jdbc.sql("select balance from account where account_number = ?")
                .param(number)
                .query(BigDecimal.class)
                .single();
    }

    private long count(String table) {
        return jdbc.sql("select count(*) from " + table).query(Long.class).single();
    }

    private void assertNothingMoved() {
        assertThat(balance(A)).isEqualByComparingTo("100");
        assertThat(balance(B)).isEqualByComparingTo("50");
        assertThat(count("ledger_transaction")).isZero();
        assertThat(count("statement_entry")).isZero();
    }

    @Test
    void movesTheMoneyAndShowsItOnBothStatements() throws Exception {
        String body = transfer(A, B, "30.25", "USD")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(30.25))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String transactionId = JsonPath.read(body, "$.transactionId");

        assertThat(balance(A)).isEqualByComparingTo("69.75");
        assertThat(balance(B)).isEqualByComparingTo("80.25");
        var admin = jwt().jwt(token -> token.claim("realm_access", Map.of("roles", List.of("ADMIN"))))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")); // a service may not read statements
        mockMvc.perform(get("/api/v1/accounts/{number}/statement", A).with(admin))
                .andExpect(jsonPath("$.totalEntries").value(1))
                .andExpect(jsonPath("$.entries[0].transactionId").value(transactionId))
                .andExpect(jsonPath("$.entries[0].type").value("DEBIT"))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(69.75));
        mockMvc.perform(get("/api/v1/accounts/{number}/statement", B).with(admin))
                .andExpect(jsonPath("$.totalEntries").value(1))
                .andExpect(jsonPath("$.entries[0].transactionId").value(transactionId))
                .andExpect(jsonPath("$.entries[0].type").value("CREDIT"))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(80.25));
    }

    @ParameterizedTest
    @CsvSource({
        "100000000001, 100000000002, 100.01, USD, 409, insufficient-funds",
        "100000000001, 100000000003, 10,     USD, 409, account-state",
        "100000000003, 100000000001, 10,     USD, 409, account-state",
        "100000000001, 100000000002, 10,     EUR, 409, currency-mismatch",
        "100000000001, 999999999999, 10,     USD, 404, account-not-found",
        "100000000001, 100000000001, 10,     USD, 400, invalid-request",
        "100000000001, 12345,        10,     USD, 400, invalid-request",
        "100000000001, 100000000002, 0,      USD, 400, invalid-request",
        "100000000001, 100000000002, -5,     USD, 400, invalid-request",
        "100000000001, 100000000002, 0.001,  USD, 400, invalid-request",
        "100000000001, 100000000002, 10.5,   JPY, 400, invalid-request",
        "100000000001, 100000000002, 10,     XAU, 400, invalid-request"
    })
    void aRefusedTransferChangesNothing(
            String from, String to, String amount, String currency, int status, String type) throws Exception {
        transfer(from, to, amount, currency)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:" + type));

        assertNothingMoved();
    }

    @Test
    void listsEveryMissingField() throws Exception {
        mockMvc.perform(post("/api/v1/ledger/transfers")
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field")
                        .value(contains("amount", "currency", "fromAccountNumber", "toAccountNumber")));
    }

    @Test
    void theDatabaseItselfRefusesANegativeBalance() {
        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> jdbc.sql("update account set balance = -0.01 where account_number = ?")
                        .param(A)
                        .update())
                .withMessageContaining("ck_account_balance");
    }

    private static String bodyOf(ResultActions result) throws Exception {
        return result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void theSameRequestAgainGetsTheSameAnswerAndMovesNothingMore() throws Exception {
        UUID key = UUID.randomUUID();

        // The whole balance: judged as a new transfer, the repeat would be refused.
        String first = bodyOf(transfer(key, A, B, "100", "USD"));
        String again = bodyOf(transfer(key, A, B, "100.00", "USD"));

        assertThat(again).isEqualTo(first);
        assertThat(balance(A)).isEqualByComparingTo("0");
        assertThat(balance(B)).isEqualByComparingTo("150");
        assertThat(count("ledger_transaction")).isEqualTo(1);
        assertThat(count("statement_entry")).isEqualTo(2);
    }

    @Test
    void theSameTransferWithANewKeyIsANewTransfer() throws Exception {
        transfer(A, B, "10", "USD").andExpect(status().isCreated());
        transfer(A, B, "10", "USD").andExpect(status().isCreated());

        assertThat(balance(A)).isEqualByComparingTo("80");
        assertThat(count("ledger_transaction")).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({
        "100000000001, 100000000002, 11, USD, null",
        "100000000002, 100000000001, 10, USD, null",
        "100000000001, 100000000003, 10, USD, null",
        "100000000001, 100000000002, 10, EUR, null",
        "100000000001, 100000000002, 10, USD, '\"Rent\"'"
    })
    void aKeyCannotBeReusedForADifferentTransfer(
            String from, String to, String amount, String currency, String description) throws Exception {
        UUID key = UUID.randomUUID();
        transfer(key, A, B, "10", "USD").andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/ledger/transfers")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountNumber": "%s", "toAccountNumber": "%s", "amount": %s, "currency": "%s",
                                 "description": %s}
                                """.formatted(from, to, amount, currency, description)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:idempotency-key-reused"));

        assertThat(balance(A)).isEqualByComparingTo("90");
        assertThat(count("ledger_transaction")).isEqualTo(1);
    }

    @Test
    void aRefusedTransferDoesNotUseUpItsKey() throws Exception {
        UUID key = UUID.randomUUID();
        transfer(key, A, B, "120", "USD").andExpect(status().isConflict());

        jdbc.sql("update account set balance = 200 where account_number = ?").param(A).update();

        transfer(key, A, B, "120", "USD").andExpect(status().isCreated());
        assertThat(balance(A)).isEqualByComparingTo("80");
    }

    @Test
    void theKeyIsRequiredAndMustBeAUuid() throws Exception {
        String body = """
                {"fromAccountNumber": "%s", "toAccountNumber": "%s", "amount": 10, "currency": "USD"}
                """.formatted(A, B);

        mockMvc.perform(post("/api/v1/ledger/transfers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Idempotency-Key")));
        mockMvc.perform(post("/api/v1/ledger/transfers")
                        .header("Idempotency-Key", "not-a-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Idempotency-Key")));

        assertNothingMoved();
    }

    /** An impatient client: the same request many times at once. */
    @Test
    void parallelCopiesOfOneRequestMoveTheMoneyOnce() throws Exception {
        UUID key = UUID.randomUUID();
        LedgerTransferRequest request = new LedgerTransferRequest(A, B, new BigDecimal("100"), Money.USD, null);
        Callable<LedgerTransferResponse> send = () -> service.transfer(key, request);

        Set<LedgerTransferResponse> answers = new HashSet<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (Future<LedgerTransferResponse> done : pool.invokeAll(Collections.nCopies(8, send))) {
                answers.add(done.get());
            }
        }

        assertThat(answers).hasSize(1);
        assertThat(balance(A)).isEqualByComparingTo("0");
        assertThat(balance(B)).isEqualByComparingTo("150");
        assertThat(count("ledger_transaction")).isEqualTo(1);
    }

    /** Opposite transfers at the same time: the typical way to lose money or to deadlock. */
    @Test
    void parallelTransfersLoseNoMoneyAndKeepTheLedgerBalanced() throws Exception {
        int perDirection = 25;
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Callable<Void>> work = List.of(
                    repeat(perDirection, A, B, "2"),
                    repeat(perDirection, B, A, "1"),
                    repeat(perDirection, A, B, "2"),
                    repeat(perDirection, B, A, "1"));
            for (Future<Void> done : pool.invokeAll(work)) {
                done.get();
            }
        }

        assertThat(balance(A)).isEqualByComparingTo("50"); // 100 - 2 * 25 * 2 + 2 * 25 * 1
        assertThat(balance(B)).isEqualByComparingTo("100");
        assertThat(count("ledger_transaction")).isEqualTo(4L * perDirection);
        assertThat(jdbc.sql("""
                        select count(*) from (
                            select transaction_id from statement_entry group by transaction_id
                            having count(*) = 2
                               and sum(case type when 'DEBIT' then amount else -amount end) = 0) balanced
                        """).query(Long.class).single())
                .isEqualTo(4L * perDirection);
    }

    /** Repeats a transfer. Under this much load the service's own retries can run out, so it tries again too. */
    private Callable<Void> repeat(int times, String from, String to, String amount) {
        LedgerTransferRequest request =
                new LedgerTransferRequest(from, to, new BigDecimal(amount), Money.USD, null);
        return () -> {
            int done = 0;
            while (done < times) {
                try {
                    service.transfer(UUID.randomUUID(), request);
                    done++;
                } catch (OptimisticLockingFailureException clash) {
                    Thread.onSpinWait();
                }
            }
            return null;
        };
    }
}
