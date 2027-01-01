package io.github.rameshbabu.bankflow.account.account;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rameshbabu.bankflow.account.SecurityConfiguration;
import io.github.rameshbabu.bankflow.account.SignedIn;
import io.github.rameshbabu.bankflow.account.customer.CustomerNotFoundException;
import io.github.rameshbabu.bankflow.common.Money;
import io.github.rameshbabu.bankflow.web.Caller;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web-layer slice: real routing, JSON and validation, with the service mocked. No database. */
@WebMvcTest(AccountController.class)
@Import(SecurityConfiguration.class)
@SignedIn(role = "ADMIN")
class AccountControllerTest {

    private static final Caller ADMIN = new Caller(null, true);

    private static final UUID CUSTOMER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String NUMBER = "100000000001";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccountService service;

    private static AccountResponse account(AccountStatus status) {
        return new AccountResponse(
                NUMBER,
                CUSTOMER_ID,
                AccountType.CHECKING,
                status,
                new BigDecimal("2500.00"),
                "USD",
                Instant.parse("2026-01-05T09:05:00Z"));
    }

    @Test
    void opensAnAccountAndReturnsItsLocation() throws Exception {
        given(service.open(ADMIN, new OpenAccountRequest(CUSTOMER_ID, AccountType.CHECKING, Money.USD)))
                .willReturn(account(AccountStatus.ACTIVE));

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": "%s", "type": "CHECKING", "currency": "USD"}
                                """.formatted(CUSTOMER_ID)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/accounts/" + NUMBER))
                .andExpect(jsonPath("$.accountNumber").value(NUMBER));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "not json",
        """
        {"type": "CHECKING", "currency": "USD"}""",
        """
        {"customerId": "11111111-1111-1111-1111-111111111111", "currency": "USD"}""",
        """
        {"customerId": "11111111-1111-1111-1111-111111111111", "type": "CHECKING"}""",
        """
        {"customerId": "not-a-uuid", "type": "CHECKING", "currency": "USD"}""",
        """
        {"customerId": "11111111-1111-1111-1111-111111111111", "type": "GOLD", "currency": "USD"}""",
        """
        {"customerId": "11111111-1111-1111-1111-111111111111", "type": "CHECKING", "currency": "ABC"}""",
        """
        {"customerId": "11111111-1111-1111-1111-111111111111", "type": "CHECKING", "currency": "XAU"}"""
    })
    void rejectsInvalidOpenRequests(String body) throws Exception {
        mockMvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void openingForAnUnknownCustomerIsNotFound() throws Exception {
        given(service.open(any(), any())).willThrow(new CustomerNotFoundException(CUSTOMER_ID));

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": "%s", "type": "SAVINGS", "currency": "USD"}
                                """.formatted(CUSTOMER_ID)))
                .andExpect(status().isNotFound());
    }

    @Test
    void showsAnAccountWithoutInternalFields() throws Exception {
        given(service.get(ADMIN, NUMBER)).willReturn(account(AccountStatus.ACTIVE));

        mockMvc.perform(get("/api/v1/accounts/{number}", NUMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(CUSTOMER_ID.toString()))
                .andExpect(jsonPath("$.type").value("CHECKING"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.balance").value(2500.00))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.openedAt").value("2026-01-05T09:05:00Z"))
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.version").doesNotExist());
    }

    @Test
    void unknownAccountIsNotFound() throws Exception {
        given(service.get(ADMIN, NUMBER)).willThrow(new AccountNotFoundException(NUMBER));

        mockMvc.perform(get("/api/v1/accounts/{number}", NUMBER)).andExpect(status().isNotFound());
    }

    @Test
    void rejectsMalformedAccountNumbersOnEveryPath() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/12345")).andExpect(status().isBadRequest());
        for (String action : List.of("freeze", "unfreeze", "close")) {
            mockMvc.perform(post("/api/v1/accounts/12345/" + action)).andExpect(status().isBadRequest());
        }

        verifyNoInteractions(service);
    }

    @Test
    void listsACustomersAccounts() throws Exception {
        given(service.listForCustomer(ADMIN, CUSTOMER_ID)).willReturn(List.of(account(AccountStatus.ACTIVE)));

        mockMvc.perform(get("/api/v1/accounts").param("customerId", CUSTOMER_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].accountNumber").value(NUMBER));
    }

    @Test
    void listingNeedsAValidCustomerId() throws Exception {
        mockMvc.perform(get("/api/v1/accounts")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/accounts").param("customerId", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void freezesUnfreezesAndCloses() throws Exception {
        given(service.freeze(ADMIN, NUMBER)).willReturn(account(AccountStatus.FROZEN));
        given(service.unfreeze(ADMIN, NUMBER)).willReturn(account(AccountStatus.ACTIVE));
        given(service.close(ADMIN, NUMBER)).willReturn(account(AccountStatus.CLOSED));

        mockMvc.perform(post("/api/v1/accounts/{number}/freeze", NUMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        mockMvc.perform(post("/api/v1/accounts/{number}/unfreeze", NUMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(post("/api/v1/accounts/{number}/close", NUMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void actionNotAllowedInTheCurrentStatusIsAConflict() throws Exception {
        given(service.close(ADMIN, NUMBER)).willThrow(new AccountStateException("already closed"));

        mockMvc.perform(post("/api/v1/accounts/{number}/close", NUMBER)).andExpect(status().isConflict());
    }
}
