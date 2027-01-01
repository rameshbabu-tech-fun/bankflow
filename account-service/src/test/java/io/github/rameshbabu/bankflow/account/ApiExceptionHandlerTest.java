package io.github.rameshbabu.bankflow.account;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.account.account.AccountService;
import io.github.rameshbabu.bankflow.account.account.AccountStateException;
import io.github.rameshbabu.bankflow.account.customer.CustomerNotFoundException;
import io.github.rameshbabu.bankflow.account.ledger.LedgerService;
import io.github.rameshbabu.bankflow.account.statement.StatementService;
import io.github.rameshbabu.bankflow.web.Caller;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The body of every kind of error: RFC 9457 Problem Details. */
@WebMvcTest
@Import(SecurityConfiguration.class)
@SignedIn(role = "ADMIN")
class ApiExceptionHandlerTest {

    private static final Caller ADMIN = new Caller(null, true);

    private static final String ACCOUNTS = "/api/v1/accounts";
    private static final String NUMBER = "100000000001";
    private static final String CUSTOMER_ID = "11111111-1111-1111-1111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccountService service;

    @MockitoBean
    private StatementService statements;

    @MockitoBean
    private LedgerService ledger;

    private static void expectProblem(ResultActions result, int status, String type) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:" + type))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    private ResultActions open(String body) throws Exception {
        return mockMvc.perform(post(ACCOUNTS).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void unknownAccount() throws Exception {
        given(service.get(ADMIN, NUMBER)).willThrow(new AccountNotFoundException(NUMBER));

        ResultActions result = mockMvc.perform(get(ACCOUNTS + "/" + NUMBER));

        expectProblem(result, 404, "account-not-found");
        result.andExpect(jsonPath("$.detail").value("Account 100000000001 was not found"))
                .andExpect(jsonPath("$.instance").value(ACCOUNTS + "/" + NUMBER));
    }

    @Test
    void unknownCustomer() throws Exception {
        given(service.listForCustomer(any(), any())).willThrow(new CustomerNotFoundException(UUID.fromString(CUSTOMER_ID)));

        expectProblem(mockMvc.perform(get(ACCOUNTS).param("customerId", CUSTOMER_ID)), 404, "customer-not-found");
    }

    @Test
    void theTwoKindsOfConflictHaveDifferentTypes() throws Exception {
        given(service.freeze(ADMIN, NUMBER))
                .willThrow(new AccountStateException("already frozen"))
                .willThrow(new ObjectOptimisticLockingFailureException(Account.class, NUMBER));

        expectProblem(mockMvc.perform(post(ACCOUNTS + "/" + NUMBER + "/freeze")), 409, "account-state");
        expectProblem(mockMvc.perform(post(ACCOUNTS + "/" + NUMBER + "/freeze")), 409, "concurrent-update");
    }

    @Test
    void listsEveryMissingField() throws Exception {
        ResultActions result = open("{}");

        expectProblem(result, 400, "invalid-request");
        result.andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("currency"))
                .andExpect(jsonPath("$.errors[0].message").value("must not be null"))
                .andExpect(jsonPath("$.errors[1].field").value("customerId"))
                .andExpect(jsonPath("$.errors[2].field").value("type"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            not-a-uuid                           | CHECKING | USD | customerId | is not a valid value
            11111111-1111-1111-1111-111111111111 | GOLD     | USD | type       | must be one of CHECKING, SAVINGS
            11111111-1111-1111-1111-111111111111 | CHECKING | ABC | currency   | is not a valid value
            11111111-1111-1111-1111-111111111111 | CHECKING | XAU | currency   | must be a real currency
            """)
    void namesTheFieldWithAWrongValue(
            String customerId, String type, String currency, String field, String message) throws Exception {
        ResultActions result = open("""
                {"customerId": "%s", "type": "%s", "currency": "%s"}
                """.formatted(customerId, type, currency));

        expectProblem(result, 400, "invalid-request");
        result.andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].message").value(message));
    }

    @Test
    void bodyThatIsNotJson() throws Exception {
        ResultActions result = open("not json");

        expectProblem(result, 400, "invalid-request");
        result.andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void malformedAccountNumber() throws Exception {
        ResultActions result = mockMvc.perform(get(ACCOUNTS + "/12345"));

        expectProblem(result, 400, "invalid-request");
        result.andExpect(jsonPath("$.errors[0].field").value("accountNumber"))
                .andExpect(jsonPath("$.errors[0].message").value("account number must be 12 digits"));
    }

    @Test
    void springsOwnErrorsAreProblemsToo() throws Exception {
        mockMvc.perform(get(ACCOUNTS))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("customerId")));
        mockMvc.perform(delete(ACCOUNTS + "/" + NUMBER))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get(ACCOUNTS + "/no/such/page"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void unexpectedErrorsDoNotLeakInternals() throws Exception {
        given(service.get(ADMIN, NUMBER)).willThrow(new IllegalStateException("password=secret at db-host-7"));

        ResultActions result = mockMvc.perform(get(ACCOUNTS + "/" + NUMBER));

        expectProblem(result, 500, "internal-error");
        result.andExpect(content().string(Matchers.not(Matchers.containsString("secret"))));
    }
}
