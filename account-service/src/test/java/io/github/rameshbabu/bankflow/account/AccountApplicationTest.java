package io.github.rameshbabu.bankflow.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import io.github.rameshbabu.bankflow.account.account.AccountRepository;
import io.github.rameshbabu.bankflow.account.customer.CustomerRepository;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class AccountApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void startsAndReportsHealthy() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void identifiesItselfOnTheInfoEndpoint() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("account-service"));
    }

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private AccountRepository accounts;

    @Test
    void runsFlywayMigrationsAndLoadsLocalDemoData() {
        assertThat(customers.count()).isEqualTo(2);
        assertThat(accounts.count()).isEqualTo(3);
        assertThat(accounts.findByAccountNumber("100000000002").orElseThrow().getBalance())
                .hasToString("10000.00 USD");
    }
}
