package io.github.rameshbabu.bankflow.account.statement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rameshbabu.bankflow.account.SecurityConfiguration;
import io.github.rameshbabu.bankflow.account.SignedIn;
import io.github.rameshbabu.bankflow.account.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.web.Caller;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web-layer slice: how query parameters are read, defaulted and validated. No database. */
@WebMvcTest(StatementController.class)
@Import(SecurityConfiguration.class)
@SignedIn(role = "ADMIN")
class StatementControllerTest {

    private static final Caller ADMIN = new Caller(null, true);

    private static final String NUMBER = "100000000001";
    private static final String STATEMENT = "/api/v1/accounts/" + NUMBER + "/statement";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StatementService service;

    @Test
    void passesEveryFilterToTheServiceAndReturnsThePage() throws Exception {
        StatementQuery query = new StatementQuery(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 31),
                EntryType.DEBIT,
                new BigDecimal("10"),
                new BigDecimal("99.99"),
                2,
                5);
        given(service.find(ADMIN, NUMBER, query)).willReturn(new StatementResponse(
                NUMBER,
                "USD",
                List.of(new StatementResponse.Entry(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        Instant.parse("2026-01-31T23:30:00Z"),
                        EntryType.DEBIT,
                        new BigDecimal("45.25"),
                        new BigDecimal("2554.75"),
                        "Groceries")),
                2, 5, 11, 3));

        mockMvc.perform(get(STATEMENT + "?from=2026-01-01&to=2026-01-31&type=DEBIT&minAmount=10&maxAmount=99.99"
                        + "&page=2&size=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0].bookedAt").value("2026-01-31T23:30:00Z"))
                .andExpect(jsonPath("$.entries[0].amount").value(45.25))
                .andExpect(jsonPath("$.totalEntries").value(11))
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    void withoutParametersAsksForTheFirstTwentyEntries() throws Exception {
        mockMvc.perform(get(STATEMENT)).andExpect(status().isOk());

        verify(service).find(ADMIN, NUMBER, new StatementQuery(null, null, null, null, null, 0, 20));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            from=yesterday                | from        | is not a valid value
            to=2026-02-30                 | to          | is not a valid value
            type=GIFT                     | type        | is not a valid value
            minAmount=lots                | minAmount   | is not a valid value
            page=first                    | page        | is not a valid value
            minAmount=-1                  | minAmount   | must be greater than or equal to 0
            page=-1                       | page        | must be greater than or equal to 0
            page=2147483647               | page        | must be less than or equal to 100000
            size=0                        | size        | must be greater than or equal to 1
            size=101                      | size        | must be less than or equal to 100
            from=2026-02-01&to=2026-01-01 | dateRange   | from must not be after to, and years must be between 1900 and 9999
            to=+999999999-12-31           | dateRange   | from must not be after to, and years must be between 1900 and 9999
            minAmount=5&maxAmount=4.99    | amountRange | minAmount must not be larger than maxAmount
            """)
    void rejectsBadParametersAndNamesThem(String parameters, String field, String message) throws Exception {
        var request = get(STATEMENT);
        for (String parameter : parameters.split("&")) {
            String[] nameAndValue = parameter.split("=");
            request.param(nameAndValue[0], nameAndValue[1]);
        }

        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:invalid-request"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].message").value(message));
        verifyNoInteractions(service);
    }

    @Test
    void reportsABadAccountNumberAndABadParameterTogether() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/12345/statement").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].field").value("accountNumber"))
                .andExpect(jsonPath("$.errors[1].field").value("size"));
    }

    @Test
    void unknownAccountIsNotFound() throws Exception {
        given(service.find(any(), eq(NUMBER), any())).willThrow(new AccountNotFoundException(NUMBER));

        mockMvc.perform(get(STATEMENT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:account-not-found"));
    }
}
