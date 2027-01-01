package io.github.rameshbabu.bankflow.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;

/**
 * Real tokens from a real Keycloak: that the demo realm, the checks of a token and the reading of roles and
 * customer id fit together. The rules themselves are tested in {@link AccessRulesTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(KeycloakContainer.class)
@EnabledIf(
        value = "io.github.rameshbabu.bankflow.account.PostgresContainer#canRun",
        disabledReason = "Docker is not running, so the Keycloak tests were skipped")
class KeycloakIT {

    private static final String ADAS = "/api/v1/accounts/100000000001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GenericContainer<?> keycloak;

    private String tokenOf(String user) {
        return KeycloakContainer.tokenOf(keycloak, user, "bankflow-cli");
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions moveMoney(String token) throws Exception {
        return call(token, post("/api/v1/ledger/transfers")
                .header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountNumber": "100000000001", "toAccountNumber": "100000000002",
                         "amount": 1, "currency": "USD"}
                        """));
    }

    @Test
    void customersSeeOnlyTheirOwnAccounts() throws Exception {
        call(tokenOf("ada"), get(ADAS)).andExpect(status().isOk());
        call(tokenOf("alan"), get(ADAS)).andExpect(status().isNotFound());
    }

    @Test
    void onlyTheAdminCanUnfreeze() throws Exception {
        String unfreeze = "/api/v1/accounts/100000000003/unfreeze";

        call(tokenOf("alan"), post(unfreeze)).andExpect(status().isForbidden());
        call(tokenOf("grace"), post(unfreeze)).andExpect(status().isOk());
    }

    @Test
    void onlyTheTransferServiceCanUseTheLedger() throws Exception {
        moveMoney(tokenOf("ada")).andExpect(status().isForbidden());
        moveMoney(tokenOf("grace")).andExpect(status().isForbidden());
        moveMoney(KeycloakContainer.tokenOfTransferService(keycloak)).andExpect(status().isCreated());
    }

    /** Alan's signature under Ada's content. */
    @Test
    void aForgedTokenIsRefused() throws Exception {
        String content = tokenOf("ada");
        String signature = tokenOf("alan");
        String forged = content.substring(0, content.lastIndexOf('.')) + signature.substring(signature.lastIndexOf('.'));

        call(forged, get(ADAS)).andExpect(status().isUnauthorized());
    }

    /** Keycloak's own "admin-cli" client gives Ada a genuine token, but without the audience "bankflow". */
    @Test
    void aTokenForAnotherApplicationIsRefused() throws Exception {
        call(KeycloakContainer.tokenOf(keycloak, "ada", "admin-cli"), get(ADAS)).andExpect(status().isUnauthorized());
    }
}
