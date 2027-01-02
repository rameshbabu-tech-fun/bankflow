package io.github.rameshbabu.bankflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rameshbabu.bankflow.gateway.StandInService.Received;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

/**
 * The running gateway between a client and two stand-in services. The tokens here are only "role.user"; real ones
 * are the job of {@link KeycloakIT}.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.http.clients.read-timeout=500ms",
            "bankflow.rate-limits.all-requests.requests=5",
            "bankflow.rate-limits.all-requests.per=1h",
            "bankflow.rate-limits.new-transfers.requests=2",
            "bankflow.rate-limits.new-transfers.per=1h"
        })
class GatewayTest {

    private static final StandInService ACCOUNTS = new StandInService();
    private static final StandInService TRANSFERS = new StandInService();

    @TestConfiguration(proxyBeanMethods = false)
    static class SimpleTokens {

        @Bean
        JwtDecoder decoder() {
            return token -> {
                String[] parts = token.split("\\.");
                return Jwt.withTokenValue(token)
                        .header("alg", "none")
                        .subject(parts[1])
                        .claim("realm_access", Map.of("roles", List.of(parts[0])))
                        .build();
            };
        }
    }

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry properties) {
        properties.add("bankflow.services.accounts", ACCOUNTS::url);
        properties.add("bankflow.services.transfers", TRANSFERS::url);
    }

    @AfterAll
    static void stopServices() {
        ACCOUNTS.stop();
        TRANSFERS.stop();
    }

    /** A new user for every test, so no test uses up the limit of another. */
    private final String user = UUID.randomUUID().toString();

    private final String token = "CUSTOMER." + user;

    private RestTestClient client;

    @BeforeEach
    void prepare(@LocalServerPort int port) {
        client = RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
        ACCOUNTS.reset();
        TRANSFERS.reset();
    }

    private ResponseSpec call(HttpMethod method, String address, String token) {
        return client.method(method)
                .uri(address)
                .headers(headers -> headers.setBearerAuth(token))
                .exchange();
    }

    private ResponseSpec get(String address) {
        return call(HttpMethod.GET, address, token);
    }

    private ResponseSpec transfer() {
        return client.post()
                .uri("/api/v1/transfers")
                .headers(headers -> headers.setBearerAuth(token))
                .header("Idempotency-Key", "my-key")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"amount\": 1}")
                .exchange();
    }

    private static ResponseSpec expectProblem(ResponseSpec answer, int status, String type) {
        answer.expectStatus().isEqualTo(status)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.type").isEqualTo("urn:bankflow:problem:" + type);
        return answer;
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/api/v1/accounts?customerId=1&note=a%20b",
        "/api/v1/accounts/100000000001",
        "/api/v1/accounts/100000000001/statement?from=2026-01-01&size=3"
    })
    void accountAddressesGoToTheAccountService(String address) {
        client.get()
                .uri(base -> URI.create(base.build() + address)) // as it is, not encoded again
                .headers(headers -> headers.setBearerAuth(token))
                .exchange()
                .expectStatus().isOk();

        assertThat(ACCOUNTS.received()).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("GET");
            assertThat(request.address()).isEqualTo(address);
        });
        assertThat(TRANSFERS.received()).isEmpty();
    }

    @Test
    void transfersGoToTheTransferServiceWithBodyKeyAndToken() {
        transfer().expectStatus().isOk();
        get("/api/v1/transfers/some-id").expectStatus().isOk();

        assertThat(TRANSFERS.received()).extracting(Received::address)
                .containsExactly("/api/v1/transfers", "/api/v1/transfers/some-id");
        Received request = TRANSFERS.received().getFirst();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.body()).isEqualTo("{\"amount\": 1}");
        assertThat(request.headers().getFirst("Authorization")).isEqualTo("Bearer " + token);
        assertThat(request.headers().getFirst("Idempotency-Key")).isEqualTo("my-key");
        assertThat(request.headers().getFirst("Content-Type")).startsWith("application/json");
        assertThat(ACCOUNTS.received()).isEmpty();
    }

    @Test
    void theAnswerOfAServiceIsPassedOnUnchanged() {
        String problem = "{\"type\":\"urn:bankflow:problem:transfer-in-progress\"}";
        TRANSFERS.willAnswer(409, "application/problem+json", problem);

        transfer()
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().valueEquals("Location", "/api/v1/somewhere")
                .expectHeader().valueEquals("Retry-After", "7")
                .expectBody(String.class).isEqualTo(problem);
    }

    /** A client could use these to pretend it came from somewhere else. */
    @Test
    void forwardedHeadersOfTheClientAreRemoved() {
        client.get()
                .uri("/api/v1/accounts")
                .headers(headers -> headers.setBearerAuth(token))
                .header("X-Forwarded-For", "10.0.0.1")
                .header("X-Forwarded-Host", "evil.example")
                .header("Forwarded", "host=evil.example")
                .exchange()
                .expectStatus().isOk();

        assertThat(ACCOUNTS.received().getFirst().headers().headerNames())
                .isNotEmpty()
                .noneMatch(name -> name.toLowerCase().contains("forwarded"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/accounts/100000000001", "/api/v1/transfers/some-id", "/no-such-page"})
    void withoutATokenNothingReachesAService(String address) {
        expectProblem(client.get().uri(address).exchange(), 401, "not-signed-in")
                .expectHeader().valueMatches("WWW-Authenticate", "Bearer.*");
        assertThat(ACCOUNTS.received()).isEmpty();
        assertThat(TRANSFERS.received()).isEmpty();
    }

    /** Not even the transfer-service, which uses the direct way. */
    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "ADMIN", "SERVICE"})
    void nobodyReachesTheLedgerThroughTheGateway(String role) {
        expectProblem(
                call(HttpMethod.POST, "/api/v1/ledger/transfers", role + "." + user), 403, "not-allowed");
        assertThat(ACCOUNTS.received()).isEmpty();
    }

    @Test
    void adminsMayComeInButServicesMayNot() {
        call(HttpMethod.GET, "/api/v1/accounts", "ADMIN." + user).expectStatus().isOk();
        expectProblem(call(HttpMethod.GET, "/api/v1/accounts", "SERVICE." + user), 403, "not-allowed");
    }

    @Test
    void newTransfersHaveTheirOwnLimit() {
        transfer().expectStatus().isOk();
        transfer().expectStatus().isOk();

        expectProblem(transfer(), 429, "too-many-requests")
                .expectHeader().valueMatches("Retry-After", "1800|1799");
        assertThat(TRANSFERS.received()).hasSize(2);

        get("/api/v1/transfers/some-id").expectStatus().isOk();
    }

    @Test
    void allRequestsOfAUserCountTogether() {
        for (int i = 0; i < 3; i++) {
            get("/api/v1/accounts").expectStatus().isOk();
        }
        get("/api/v1/transfers/some-id").expectStatus().isOk();
        transfer().expectStatus().isOk();

        expectProblem(get("/api/v1/accounts"), 429, "too-many-requests");
        expectProblem(get("/api/v1/transfers/some-id"), 429, "too-many-requests");

        call(HttpMethod.GET, "/api/v1/accounts", "CUSTOMER.someone-else").expectStatus().isOk();
    }

    @Test
    void aServiceThatDoesNotAnswerInTimeIsA503() {
        TRANSFERS.willTake(1500);

        expectProblem(transfer(), 503, "service-unavailable").expectHeader().valueEquals("Retry-After", "10");
        assertThat(TRANSFERS.received()).hasSize(1); // the gateway does not repeat it on its own
    }
}
