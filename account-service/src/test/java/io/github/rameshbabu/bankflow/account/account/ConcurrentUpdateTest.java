package io.github.rameshbabu.bankflow.account.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rameshbabu.bankflow.account.SignedIn;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Two requests change the same account at the same time, with real commits. Not transactional like
 * the other API tests, so it has its own database and cannot disturb theirs.
 */
@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:concurrent-update-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
@AutoConfigureMockMvc
@SignedIn(role = "ADMIN")
class ConcurrentUpdateTest {

    private static final String NUMBER = "100000000001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @MockitoSpyBean
    private AccountRepository accounts;

    @Test
    void theLaterOfTwoClashingUpdatesGetsAConflictAndChangesNothing() throws Exception {
        // Right after the request has loaded the account, someone else's update commits. (The sibling
        // query does the loading: Mockito cannot call the real method behind a repository interface.)
        doAnswer(call -> {
                    Object loaded = accounts.findWithCustomerByAccountNumber(NUMBER);
                    someoneElseUpdatesTheAccount();
                    return loaded;
                })
                .when(accounts)
                .findByAccountNumber(NUMBER);

        mockMvc.perform(post("/api/v1/accounts/{number}/freeze", NUMBER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:bankflow:problem:concurrent-update"));

        String saved = jdbc.sql("select status from account where account_number = ?")
                .param(NUMBER)
                .query(String.class)
                .single();
        assertThat(saved).isEqualTo("ACTIVE");
    }

    private void someoneElseUpdatesTheAccount() {
        TransactionTemplate separate = new TransactionTemplate(transactions);
        separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        separate.executeWithoutResult(tx -> jdbc.sql(
                        "update account set version = version + 1 where account_number = ?")
                .param(NUMBER)
                .update());
    }
}
