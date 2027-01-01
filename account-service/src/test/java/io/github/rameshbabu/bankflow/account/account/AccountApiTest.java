package io.github.rameshbabu.bankflow.account.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rameshbabu.bankflow.account.SignedIn;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** The API end to end: controller, service and database, using the demo data. Rolled back after each test. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@SignedIn(role = "ADMIN")
class AccountApiTest {

    private static final String ADA = "11111111-1111-1111-1111-111111111111";
    private static final String NOBODY = "99999999-9999-9999-9999-999999999999";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private EntityManager em;

    @Test
    void opensAnAccountThatCanBeReadBackAndClosed() throws Exception {
        String location = mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": "%s", "type": "SAVINGS", "currency": "USD"}
                                """.formatted(ADA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balance").value(0.00))
                .andReturn().getResponse().getHeader("Location");
        flushAndClear();

        mockMvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(ADA))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(get("/api/v1/accounts").param("customerId", ADA))
                .andExpect(jsonPath("$.length()").value(3));

        mockMvc.perform(post(location + "/close")).andExpect(status().isOk());
        flushAndClear();
        mockMvc.perform(get(location)).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void freezeIsSavedAndCannotBeRepeated() throws Exception {
        mockMvc.perform(post("/api/v1/accounts/100000000001/freeze")).andExpect(status().isOk());
        flushAndClear();

        assertThat(accounts.findByAccountNumber("100000000001").orElseThrow().getStatus())
                .isEqualTo(AccountStatus.FROZEN);
        mockMvc.perform(post("/api/v1/accounts/100000000001/freeze")).andExpect(status().isConflict());
    }

    @Test
    void cannotCloseAnAccountThatStillHoldsMoney() throws Exception {
        mockMvc.perform(post("/api/v1/accounts/100000000002/close")).andExpect(status().isConflict());
    }

    @Test
    void unknownAccountAndCustomerAreNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/999999999999")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/accounts").param("customerId", NOBODY)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": "%s", "type": "SAVINGS", "currency": "USD"}
                                """.formatted(NOBODY)))
                .andExpect(status().isNotFound());
    }

    /** Sends pending changes to the database and forgets loaded entities, so the next read is real. */
    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}
