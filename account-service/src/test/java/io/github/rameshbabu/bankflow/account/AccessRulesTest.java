package io.github.rameshbabu.bankflow.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Who can do what, with the demo data: two accounts of Ada and one of Alan. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccessRulesTest {

    private static final String ACCOUNTS = "/api/v1/accounts";
    private static final String ADAS = ACCOUNTS + "/100000000001";
    private static final String ALANS = ACCOUNTS + "/100000000003";

    @Autowired
    private MockMvc mockMvc;

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request);
    }

    private ResultActions openFor(String customerId) throws Exception {
        return call(post(ACCOUNTS).contentType(MediaType.APPLICATION_JSON).content("""
                {"customerId": "%s", "type": "SAVINGS", "currency": "USD"}
                """.formatted(customerId)));
    }

    private ResultActions moveMoney() throws Exception {
        return call(post("/api/v1/ledger/transfers")
                .header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountNumber": "100000000001", "toAccountNumber": "100000000002",
                         "amount": 1, "currency": "USD"}
                        """));
    }

    private static void expectProblem(ResultActions result, int status, String type) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:" + type));
    }

    @ParameterizedTest
    @ValueSource(strings = {ADAS, ADAS + "/statement", ACCOUNTS + "?customerId=" + SignedIn.ADA, "/no-such-page"})
    void withoutATokenNothingIsShown(String address) throws Exception {
        ResultActions result = call(get(address));

        expectProblem(result, 401, "not-signed-in");
        result.andExpect(header().string("WWW-Authenticate", Matchers.startsWith("Bearer")));
    }

    @Test
    void withoutATokenNothingCanBeChanged() throws Exception {
        expectProblem(call(post(ADAS + "/freeze")), 401, "not-signed-in");
        expectProblem(openFor(SignedIn.ADA), 401, "not-signed-in");
        expectProblem(moveMoney(), 401, "not-signed-in");
    }

    @Test
    @SignedIn(role = "CUSTOMER", customerId = SignedIn.ADA)
    void customersUseTheirOwnAccounts() throws Exception {
        call(get(ADAS)).andExpect(status().isOk());
        call(get(ADAS + "/statement")).andExpect(status().isOk());
        call(get(ACCOUNTS).param("customerId", SignedIn.ADA)).andExpect(jsonPath("$.length()").value(2));
        openFor(SignedIn.ADA).andExpect(status().isCreated());
        call(post(ADAS + "/freeze")).andExpect(status().isOk());
    }

    /** If the answers differed, customers could find out which account numbers exist. */
    @ParameterizedTest
    @CsvSource({"GET, ''", "GET, /statement", "POST, /freeze", "POST, /close"})
    @SignedIn(role = "CUSTOMER", customerId = SignedIn.ADA)
    void someoneElsesAccountLooksLikeNoAccount(String method, String action) throws Exception {
        String someoneElses = answer(method, "100000000003", action);
        String unknown = answer(method, "999999999999", action);

        assertThat(someoneElses).isEqualTo(unknown.replace("999999999999", "100000000003"));
    }

    private String answer(String method, String number, String action) throws Exception {
        String address = ACCOUNTS + "/" + number + action;
        ResultActions result = call(method.equals("GET") ? get(address) : post(address));
        expectProblem(result, 404, "account-not-found");
        return result.andReturn().getResponse().getContentAsString();
    }

    @Test
    @SignedIn(role = "CUSTOMER", customerId = SignedIn.ADA)
    void customersCannotListOrOpenAccountsOfOthers() throws Exception {
        expectProblem(call(get(ACCOUNTS).param("customerId", SignedIn.ALAN)), 404, "customer-not-found");
        expectProblem(openFor(SignedIn.ALAN), 404, "customer-not-found");
    }

    @Test
    @SignedIn(role = "CUSTOMER", customerId = SignedIn.ADA)
    void customersCannotUnfreezeOrUseTheLedger() throws Exception {
        expectProblem(call(post(ADAS + "/unfreeze")), 403, "not-allowed");
        expectProblem(moveMoney(), 403, "not-allowed");
    }

    /** For example when someone forgot to fill in the customer id in Keycloak. */
    @Test
    @SignedIn(role = "CUSTOMER")
    void aCustomerWithoutACustomerIdOwnsNothing() throws Exception {
        expectProblem(call(get(ADAS)), 404, "account-not-found");
        expectProblem(call(get(ACCOUNTS).param("customerId", SignedIn.ADA)), 404, "customer-not-found");
    }

    @Test
    @SignedIn(role = "ADMIN")
    void adminsManageAllAccountsButCannotMoveMoney() throws Exception {
        call(get(ADAS)).andExpect(status().isOk());
        call(get(ALANS + "/statement")).andExpect(status().isOk());
        call(post(ALANS + "/unfreeze")).andExpect(status().isOk());
        openFor(SignedIn.ALAN).andExpect(status().isCreated());
        expectProblem(moveMoney(), 403, "not-allowed");
    }

    @Test
    @SignedIn(role = "SERVICE")
    void servicesCanUseOnlyTheLedger() throws Exception {
        moveMoney().andExpect(status().isCreated());
        expectProblem(call(get(ADAS)), 403, "not-allowed");
    }

    @Test
    @SignedIn(role = "offline_access") // a role that Keycloak gives to everybody
    void otherRolesCountForNothing() throws Exception {
        expectProblem(call(get(ADAS)), 403, "not-allowed");
    }

    @Test
    void healthAndInfoNeedNoToken() throws Exception {
        call(get("/actuator/health")).andExpect(status().isOk());
        call(get("/actuator/info")).andExpect(status().isOk());
    }
}
