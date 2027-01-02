package io.github.rameshbabu.bankflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Objects;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;

/** The running gateway, called over HTTP with real tokens from a real Keycloak. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"bankflow.rate-limits.all-requests.requests=2", "bankflow.rate-limits.all-requests.per=1h"})
@Import(KeycloakContainer.class)
@EnabledIf(
        value = "io.github.rameshbabu.bankflow.gateway.KeycloakContainer#canRun",
        disabledReason = "Docker is not running, so the Keycloak tests were skipped")
class KeycloakIT {

    private static final StandInService ACCOUNTS = new StandInService();

    @DynamicPropertySource
    static void address(DynamicPropertyRegistry properties) {
        properties.add("bankflow.services.accounts", ACCOUNTS::url);
    }

    @AfterAll
    static void stopService() {
        ACCOUNTS.stop();
    }

    @LocalServerPort
    private int port;

    @Autowired
    private GenericContainer<?> keycloak;

    private HttpStatusCode listAccounts(String token) {
        return Objects.requireNonNull(RestClient.create()
                .get()
                .uri("http://localhost:" + port + "/api/v1/accounts")
                .header("Authorization", "Bearer " + token)
                .exchange((request, response) -> response.getStatusCode()));
    }

    /** A new token does not help: what counts is the user it belongs to. */
    @Test
    void passesTheTokenOnAndCountsPerUser() {
        String first = KeycloakContainer.tokenOf(keycloak, "ada", "bankflow-cli");
        String second = KeycloakContainer.tokenOf(keycloak, "ada", "bankflow-cli");

        assertThat(listAccounts(first).value()).isEqualTo(200);
        assertThat(listAccounts(second).value()).isEqualTo(200);
        assertThat(listAccounts(second).value()).isEqualTo(429);
        assertThat(listAccounts(KeycloakContainer.tokenOf(keycloak, "alan", "bankflow-cli")).value())
                .isEqualTo(200);

        assertThat(ACCOUNTS.received())
                .hasSize(3)
                .first()
                .satisfies(request ->
                        assertThat(request.headers().getFirst("Authorization")).isEqualTo("Bearer " + first));
    }

    @Test
    void refusesOtherTokens() {
        assertThat(listAccounts("not-a-token").value()).isEqualTo(401);
        assertThat(listAccounts(KeycloakContainer.tokenOf(keycloak, "ada", "admin-cli")).value())
                .isEqualTo(401);
        assertThat(listAccounts(KeycloakContainer.tokenOfTransferService(keycloak)).value())
                .isEqualTo(403);
    }
}
