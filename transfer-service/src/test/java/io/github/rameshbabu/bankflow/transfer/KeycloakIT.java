package io.github.rameshbabu.bankflow.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.GenericContainer;

/**
 * A transfer with real tokens from a real Keycloak. The account-service is a small stand-in that remembers
 * which token each of the two calls brought.
 */
@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:keycloak-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
@AutoConfigureMockMvc
@Import(KeycloakContainer.class)
@EnabledIf(
        value = "io.github.rameshbabu.bankflow.transfer.PostgresContainer#canRun",
        disabledReason = "Docker is not running, so the Keycloak tests were skipped")
class KeycloakIT {

    private static final Map<String, List<String>> TOKENS = new ConcurrentHashMap<>();
    private static HttpServer accountService;

    @BeforeAll
    static void startAccountService() throws IOException {
        accountService = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        accountService.createContext("/", KeycloakIT::answer);
        accountService.start();
    }

    @AfterAll
    static void stopAccountService() {
        accountService.stop(0);
    }

    @DynamicPropertySource
    static void address(DynamicPropertyRegistry properties) {
        properties.add(
                "bankflow.ledger.url",
                () -> "http://localhost:" + accountService.getAddress().getPort());
    }

    /** All accounts are Ada's, and the ledger says yes to everything. */
    private static void answer(HttpExchange call) throws IOException {
        boolean ledger = call.getRequestURI().getPath().startsWith("/api/v1/ledger");
        String token = call.getRequestHeaders().getFirst("Authorization").replace("Bearer ", "");
        TOKENS.computeIfAbsent(ledger ? "ledger" : "accounts", name -> new CopyOnWriteArrayList<>()).add(token);

        call.getRequestBody().readAllBytes();
        byte[] body = "{\"customerId\": \"%s\"}".formatted(SignedIn.ADA).getBytes();
        call.getResponseHeaders().add("Content-Type", "application/json");
        call.sendResponseHeaders(ledger ? 201 : 200, body.length);
        call.getResponseBody().write(body);
        call.close();
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GenericContainer<?> keycloak;

    @Autowired
    private JwtDecoder tokens;

    @BeforeEach
    void forgetTokens() {
        TOKENS.clear();
    }

    private ResultActions transferAs(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/transfers")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountNumber": "100000000001", "toAccountNumber": "100000000002",
                         "amount": 1, "currency": "USD"}
                        """));
    }

    @Test
    void asksForTheAccountAsTheCustomerAndForTheMoneyAsItself() throws Exception {
        String ada = KeycloakContainer.tokenOf(keycloak, "ada", "bankflow-cli");

        transferAs(ada).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("POSTED"));
        transferAs(ada).andExpect(status().isCreated());

        assertThat(TOKENS.get("accounts")).containsExactly(ada, ada);
        assertThat(TOKENS.get("ledger")).hasSize(2).containsOnly(TOKENS.get("ledger").getFirst()); // signed in once
        assertThat(tokens.decode(TOKENS.get("ledger").getFirst()).getClaims())
                .containsEntry("azp", "transfer-service")
                .containsEntry("realm_access", Map.of("roles", List.of("SERVICE")));
    }

    @Test
    void someoneElsesAccountAndTheWrongRoleNeverReachTheLedger() throws Exception {
        transferAs(KeycloakContainer.tokenOf(keycloak, "alan", "bankflow-cli")).andExpect(status().isNotFound());
        transferAs(KeycloakContainer.tokenOf(keycloak, "grace", "bankflow-cli")).andExpect(status().isForbidden());

        assertThat(TOKENS).doesNotContainKey("ledger");
    }
}
