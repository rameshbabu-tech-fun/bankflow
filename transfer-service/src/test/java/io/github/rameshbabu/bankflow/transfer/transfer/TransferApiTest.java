package io.github.rameshbabu.bankflow.transfer.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.rameshbabu.bankflow.common.Money;
import io.github.rameshbabu.bankflow.transfer.SignedIn;
import io.github.rameshbabu.bankflow.transfer.account.AccountClient;
import io.github.rameshbabu.bankflow.transfer.account.AccountsUnavailableException;
import io.github.rameshbabu.bankflow.transfer.ledger.LedgerClient;
import io.github.rameshbabu.bankflow.transfer.ledger.LedgerUnavailableException;
import io.github.rameshbabu.bankflow.web.Caller;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The transfer API end to end with real commits, so it has its own database. Only the account-service is a
 * mock: all accounts are Ada's, and the ledger moves the money unless a test says otherwise. The daily limit is 100 USD.
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:transfer-api-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
    "bankflow.transfers.daily-limits.USD=100",
    "bankflow.outbox.poll-interval=1h" // so the events stay as the tests left them
})
@AutoConfigureMockMvc
@SignedIn(role = "CUSTOMER", customerId = SignedIn.ADA)
class TransferApiTest {

    private static final Caller ADA = new Caller(UUID.fromString(SignedIn.ADA), false);

    private static final String A = "100000000001";
    private static final String B = "100000000002";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransferService service;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private AccountClient accounts;

    @MockitoBean
    private LedgerClient ledger;

    @BeforeEach
    void startEmpty() {
        jdbc.sql("delete from outbox_event").update();
        jdbc.sql("delete from transfer").update();
        jdbc.sql("delete from payer").update();
        given(accounts.ownerOf(any())).willReturn(Optional.of(ADA.customerId()));
        given(ledger.move(any())).willReturn(Optional.empty());
    }

    private ResultActions send(UUID key, String from, String to, String amount, String currency) throws Exception {
        return mockMvc.perform(post("/api/v1/transfers")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountNumber": "%s", "toAccountNumber": "%s", "amount": %s, "currency": "%s"}
                        """.formatted(from, to, amount, currency)));
    }

    private ResultActions send(String amount) throws Exception {
        return send(UUID.randomUUID(), A, B, amount, "USD");
    }

    private static void expectPosted(ResultActions result) throws Exception {
        result.andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("POSTED"));
    }

    private static void expectRejected(ResultActions result, RejectionReason reason) throws Exception {
        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value(reason.name()));
    }

    private static void expectProblem(ResultActions result, int status, String type) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:" + type));
    }

    private static String bodyOf(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private long transfers() {
        return jdbc.sql("select count(*) from transfer").query(Long.class).single();
    }

    /** Makes every transfer look older, instead of waiting. */
    private void age(String column, int seconds) {
        jdbc.sql("update transfer set %1$s = %1$s - interval '%2$d' second".formatted(column, seconds)).update();
    }

    @Test
    void makesATransferThatCanBeLookedUp() throws Exception {
        ResultActions result = send("30.25");

        expectPosted(result);
        String id = JsonPath.read(bodyOf(result), "$.id");
        result.andExpect(header().string("Location", "/api/v1/transfers/" + id))
                .andExpect(jsonPath("$.amount").value(30.25))
                .andExpect(jsonPath("$.rejectionReason").isEmpty())
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
        String lookedUp = bodyOf(mockMvc.perform(get("/api/v1/transfers/{id}", id)).andExpect(status().isOk()));
        assertThat(lookedUp).isEqualTo(bodyOf(result));
    }

    @Test
    void anUnknownTransferIsNotFound() throws Exception {
        expectProblem(
                mockMvc.perform(get("/api/v1/transfers/{id}", UUID.randomUUID())), 404, "transfer-not-found");
        mockMvc.perform(get("/api/v1/transfers/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void aRefusalOfTheLedgerIsKeptWithItsReason() throws Exception {
        given(ledger.move(any())).willReturn(Optional.of(RejectionReason.INSUFFICIENT_FUNDS));
        UUID key = UUID.randomUUID();

        ResultActions first = send(key, A, B, "10", "USD");
        expectRejected(first, RejectionReason.INSUFFICIENT_FUNDS);

        // A finished transfer stays finished: the same key gets the same answer, without asking again.
        assertThat(bodyOf(send(key, A, B, "10", "USD"))).isEqualTo(bodyOf(first));
        then(ledger).should(times(1)).move(any());
    }

    @ParameterizedTest
    @CsvSource({
        "100000000001, 100000000001, 10,    USD, differentAccounts",
        "100000000001, 12345,        10,    USD, toAccountNumber",
        "100000000001, 100000000002, 0,     USD, amount",
        "100000000001, 100000000002, -5,    USD, amount",
        "100000000001, 100000000002, 0.001, USD, amountPrecision",
        "100000000001, 100000000002, 10,    XAU, currency"
    })
    void invalidInputSavesNothing(String from, String to, String amount, String currency, String field)
            throws Exception {
        ResultActions result = send(UUID.randomUUID(), from, to, amount, currency);

        expectProblem(result, 400, "invalid-request");
        result.andExpect(jsonPath("$.errors[*].field").value(contains(field)));
        assertThat(transfers()).isZero();
        then(ledger).should(never()).move(any());
    }

    @Test
    void theKeyIsRequired() throws Exception {
        mockMvc.perform(post("/api/v1/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountNumber": "%s", "toAccountNumber": "%s", "amount": 10, "currency": "USD"}
                        """.formatted(A, B)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Idempotency-Key")));
    }

    // Whose account, whose transfer

    /** The answer is the same for an account that does not exist, and no trace is left in the other's limit. */
    @Test
    void nobodyCanPayFromSomeoneElsesAccount() throws Exception {
        given(accounts.ownerOf(A)).willReturn(Optional.of(UUID.fromString(SignedIn.ALAN)));
        expectProblem(send("10"), 404, "account-not-found");

        given(accounts.ownerOf(A)).willReturn(Optional.empty());
        expectProblem(send("10"), 404, "account-not-found");

        assertThat(transfers()).isZero();
        assertThat(jdbc.sql("select count(*) from payer").query(Long.class).single()).isZero();
        then(ledger).should(never()).move(any());
    }

    /** Knowing someone's key and request must not be enough to read the answer. */
    @Test
    void someoneElsesKeyDoesNotReturnTheirTransfer() throws Exception {
        UUID key = UUID.randomUUID();
        expectPosted(send(key, A, B, "10", "USD"));

        given(accounts.ownerOf(A)).willReturn(Optional.empty()); // what Alan gets for Ada's account
        expectProblem(send(key, A, B, "10", "USD"), 404, "account-not-found");
    }

    @Test
    void withoutAnAnswerAboutTheAccountNothingIsSaved() throws Exception {
        given(accounts.ownerOf(any())).willThrow(new AccountsUnavailableException(null));

        ResultActions result = send("10");

        expectProblem(result, 503, "accounts-unavailable");
        result.andExpect(header().string("Retry-After", "10"));
        assertThat(transfers()).isZero();
    }

    @Test
    void onlyItsMakerAndTheBankCanLookUpATransfer() throws Exception {
        UUID id = UUID.fromString(JsonPath.read(bodyOf(send("10")), "$.id"));
        Caller alan = new Caller(UUID.fromString(SignedIn.ALAN), false);
        Caller grace = new Caller(null, true);

        assertThat(service.get(ADA, id).id()).isEqualTo(id);
        assertThat(service.get(grace, id).id()).isEqualTo(id);
        assertThatExceptionOfType(TransferNotFoundException.class).isThrownBy(() -> service.get(alan, id));
    }

    /** Transfers from before Day 14 have no customer, and neither has a user without a customer id. */
    @Test
    void aTransferWithoutACustomerIsOnlyForTheBank() throws Exception {
        UUID id = UUID.fromString(JsonPath.read(bodyOf(send("10")), "$.id"));
        jdbc.sql("update transfer set customer_id = null").update();
        Caller withoutCustomerId = new Caller(null, false);

        assertThat(service.get(new Caller(null, true), id).id()).isEqualTo(id);
        assertThatExceptionOfType(TransferNotFoundException.class).isThrownBy(() -> service.get(ADA, id));
        assertThatExceptionOfType(TransferNotFoundException.class)
                .isThrownBy(() -> service.get(withoutCustomerId, id));
    }

    @Test
    @SignedIn(role = "ADMIN")
    void anAdminCannotMakeATransfer() throws Exception {
        expectProblem(send("10"), 403, "not-allowed");
        assertThat(transfers()).isZero();
    }

    @Test
    @WithAnonymousUser
    void withoutATokenNothingWorks() throws Exception {
        expectProblem(send("10"), 401, "not-signed-in");
        expectProblem(mockMvc.perform(get("/api/v1/transfers/{id}", UUID.randomUUID())), 401, "not-signed-in");
        assertThat(transfers()).isZero();
    }

    // Daily limit

    @Test
    void theDailyLimitCanBeUsedUpButNotExceeded() throws Exception {
        expectPosted(send("60"));
        expectRejected(send("40.01"), RejectionReason.DAILY_LIMIT_EXCEEDED);
        expectPosted(send("40")); // the rejected transfer did not count
        expectRejected(send("0.01"), RejectionReason.DAILY_LIMIT_EXCEEDED);

        then(ledger).should(times(2)).move(any());
    }

    @Test
    void theLimitIsPerPayingAccount() throws Exception {
        expectPosted(send("100"));

        expectPosted(send(UUID.randomUUID(), B, A, "100", "USD"));
    }

    @Test
    void theLimitIsPerCurrency() throws Exception {
        expectPosted(send("100"));

        expectPosted(send(UUID.randomUUID(), A, B, "100", "EUR"));
    }

    @Test
    void theNextDayStartsFromZero() throws Exception {
        expectPosted(send("100"));
        age("created_at", 24 * 60 * 60);

        expectPosted(send("100"));
    }

    @Test
    void aPendingTransferCountsBecauseItsMoneyMayStillMove() throws Exception {
        given(ledger.move(any())).willThrow(new LedgerUnavailableException(null)).willReturn(Optional.empty());

        expectProblem(send("60"), 503, "ledger-unavailable");

        expectRejected(send("60"), RejectionReason.DAILY_LIMIT_EXCEEDED);
    }

    /** Each transfer alone fits in the limit; together only 5 of the 12 do. */
    @Test
    void parallelTransfersCannotExceedTheLimitTogether() throws Exception {
        TransferRequest request = new TransferRequest(A, B, new BigDecimal("20"), Money.USD, null);
        List<Callable<TransferResponse>> work = Stream.generate(
                        () -> (Callable<TransferResponse>) () -> service.transfer(ADA, UUID.randomUUID(), request))
                .limit(12)
                .toList();

        assertThat(runAtOnce(work))
                .extracting(TransferResponse::status)
                .containsOnly(TransferStatus.POSTED, TransferStatus.REJECTED)
                .filteredOn(TransferStatus.POSTED::equals)
                .hasSize(5);
    }

    // Repeated requests

    @Test
    void theSameRequestAgainGetsTheSameAnswer() throws Exception {
        UUID key = UUID.randomUUID();

        // The whole limit: judged as a new transfer, the repeat would be refused.
        String first = bodyOf(send(key, A, B, "100", "USD").andExpect(status().isCreated()));
        String again = bodyOf(send(key, A, B, "100.00", "USD").andExpect(status().isCreated()));

        assertThat(again).isEqualTo(first);
        assertThat(transfers()).isEqualTo(1);
        then(ledger).should(times(1)).move(any());
    }

    @ParameterizedTest
    @CsvSource({
        "100000000001, 100000000002, 11, USD",
        "100000000002, 100000000001, 10, USD",
        "100000000001, 100000000003, 10, USD",
        "100000000001, 100000000002, 10, EUR"
    })
    void aKeyCannotBeReusedForADifferentTransfer(String from, String to, String amount, String currency)
            throws Exception {
        UUID key = UUID.randomUUID();
        expectPosted(send(key, A, B, "10", "USD"));

        expectProblem(send(key, from, to, amount, currency), 422, "idempotency-key-reused");
        assertThat(transfers()).isEqualTo(1);
    }

    @Test
    void afterAnOutageTheSameRequestFinishesTheTransfer() throws Exception {
        List<UUID> ledgerKeys = new ArrayList<>();
        given(ledger.move(any())).willAnswer(call -> {
            ledgerKeys.add(call.getArgument(0, Transfer.class).getId());
            if (ledgerKeys.size() == 1) {
                throw new LedgerUnavailableException(null);
            }
            return Optional.empty();
        });
        UUID key = UUID.randomUUID();

        ResultActions failed = send(key, A, B, "100", "USD");
        expectProblem(failed, 503, "ledger-unavailable");
        failed.andExpect(header().string("Retry-After", "10"));

        // Straight away, the first attempt could still be running in the ledger.
        expectProblem(send(key, A, B, "100", "USD"), 409, "transfer-in-progress");

        age("last_attempt_at", 10);
        expectPosted(send(key, A, B, "100", "USD"));
        assertThat(transfers()).isEqualTo(1);
        assertThat(ledgerKeys).hasSize(2);
        assertThat(ledgerKeys.get(0)).isEqualTo(ledgerKeys.get(1)); // so the ledger moves the money once
    }

    /** An impatient client: the same request many times at once. Only one copy may reach the ledger. */
    @Test
    void parallelCopiesOfOneRequestAskTheLedgerOnce() throws Exception {
        UUID key = UUID.randomUUID();
        TransferRequest request = new TransferRequest(A, B, new BigDecimal("10"), Money.USD, null);
        Callable<TransferResponse> copy = () -> {
            try {
                return service.transfer(ADA, key, request);
            } catch (TransferInProgressException stillRunning) {
                return null;
            }
        };

        runAtOnce(Stream.generate(() -> copy).limit(8).toList());

        assertThat(transfers()).isEqualTo(1);
        then(ledger).should(times(1)).move(any());
    }

    // Events

    private List<String> eventPayloads() {
        return jdbc.sql("select payload from outbox_event where type = 'TransferPosted'")
                .query(String.class)
                .list();
    }

    @Test
    void aPostedTransferLeavesOneEventInTheOutbox() throws Exception {
        UUID key = UUID.randomUUID();
        String transfer = bodyOf(send(key, A, B, "30.25", "USD"));
        send(key, A, B, "30.25", "USD"); // a repeat reports nothing new

        assertThat(eventPayloads()).singleElement().satisfies(event -> {
            assertThat(JsonPath.<String>read(event, "$.transferId")).isEqualTo(JsonPath.read(transfer, "$.id"));
            assertThat(JsonPath.<String>read(event, "$.fromAccountNumber")).isEqualTo(A);
            assertThat(JsonPath.<String>read(event, "$.toAccountNumber")).isEqualTo(B);
            assertThat(JsonPath.<Double>read(event, "$.amount")).isEqualTo(30.25);
            assertThat(JsonPath.<String>read(event, "$.currency")).isEqualTo("USD");
            assertThat(JsonPath.<String>read(event, "$.postedAt")).isEqualTo(JsonPath.read(transfer, "$.completedAt"));
        });
    }

    @Test
    void aTransferThatIsNotPostedLeavesNoEvent() throws Exception {
        expectRejected(send("100.01"), RejectionReason.DAILY_LIMIT_EXCEEDED);
        given(ledger.move(any()))
                .willReturn(Optional.of(RejectionReason.INSUFFICIENT_FUNDS))
                .willThrow(new LedgerUnavailableException(null));
        expectRejected(send("10"), RejectionReason.INSUFFICIENT_FUNDS);
        expectProblem(send("10"), 503, "ledger-unavailable");

        assertThat(eventPayloads()).isEmpty();
    }

    /** An event that is already there makes saving the new one fail, just after the transfer was updated. */
    @Test
    void ifTheEventCannotBeSavedTheTransferIsNotPostedEither() {
        given(ledger.move(any())).willAnswer(call -> {
            jdbc.sql("""
                            insert into outbox_event (id, type, transfer_id, payload, created_at)
                            select id, 'TransferPosted', id, '{}', created_at from transfer
                            """).update();
            return Optional.empty();
        });
        TransferRequest request = new TransferRequest(A, B, new BigDecimal("10"), Money.USD, null);

        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> service.transfer(ADA, UUID.randomUUID(), request));

        assertThat(jdbc.sql("select status from transfer").query(String.class).single()).isEqualTo("PENDING");
    }

    /** Another attempt changes the transfer during the call to the ledger. */
    @Test
    void ifTheTransferCannotBeSavedThereIsNoEvent() {
        given(ledger.move(any())).willAnswer(call -> {
            jdbc.sql("update transfer set version = version + 1").update();
            return Optional.empty();
        });
        TransferRequest request = new TransferRequest(A, B, new BigDecimal("10"), Money.USD, null);

        assertThatExceptionOfType(ConcurrencyFailureException.class)
                .isThrownBy(() -> service.transfer(ADA, UUID.randomUUID(), request));

        assertThat(eventPayloads()).isEmpty();
    }

    private static <T> List<T> runAtOnce(List<Callable<T>> work) throws Exception {
        List<T> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(work.size())) {
            for (Future<T> done : pool.invokeAll(work)) {
                results.add(done.get());
            }
        }
        return results;
    }
}
