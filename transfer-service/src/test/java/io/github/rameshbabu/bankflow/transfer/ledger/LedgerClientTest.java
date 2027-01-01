package io.github.rameshbabu.bankflow.transfer.ledger;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import io.github.rameshbabu.bankflow.transfer.transfer.RejectionReason;
import io.github.rameshbabu.bankflow.transfer.transfer.Transfer;
import java.net.SocketTimeoutException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.restclient.test.autoconfigure.RestClientTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.HttpClientErrorException;

/** The request sent to the ledger, and what each of its answers means. The ledger is a mock. */
@RestClientTest(components = LedgerClient.class, properties = "bankflow.ledger.url=http://ledger")
class LedgerClientTest {

    /** Signs in with a fixed token. The real sign-in is tested with a real Keycloak in {@code KeycloakIT}. */
    @TestConfiguration(proxyBeanMethods = false)
    static class FakeSignIn {

        static RuntimeException failure;

        @Bean
        LedgerSignIn signIn() {
            LedgerSignIn signIn = mock();
            given(signIn.interceptor()).willReturn((request, body, next) -> {
                if (failure != null) {
                    throw failure;
                }
                request.getHeaders().setBearerAuth("service-token");
                return next.execute(request, body);
            });
            return signIn;
        }
    }

    @AfterEach
    void signInWorksAgain() {
        FakeSignIn.failure = null;
    }

    @Autowired
    private LedgerClient client;

    @Autowired
    private MockRestServiceServer ledger;

    private final Transfer transfer =
            Transfer.request(UUID.randomUUID(), UUID.randomUUID(), "100000000001", "100000000002", usd("25.50"), "Rent");

    private void ledgerAnswers(ResponseCreator answer) {
        ledger.expect(requestTo("http://ledger/api/v1/ledger/transfers")).andRespond(answer);
    }

    private static ResponseCreator problem(int status, String type) {
        return withStatus(HttpStatus.valueOf(status))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("""
                        {"type": "urn:bankflow:problem:%s", "title": "T", "status": %d, "detail": "D"}
                        """.formatted(type, status));
    }

    @Test
    void sendsTheTransferWithItsIdAsTheIdempotencyKey() {
        ledger.expect(requestTo("http://ledger/api/v1/ledger/transfers"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer service-token"))
                .andExpect(header("Idempotency-Key", transfer.getId().toString()))
                .andExpect(content().json("""
                        {"fromAccountNumber": "100000000001", "toAccountNumber": "100000000002",
                         "amount": 25.50, "currency": "USD", "description": "Rent"}
                        """))
                .andRespond(withStatus(HttpStatus.CREATED));

        assertThat(client.move(transfer)).isEmpty();
        ledger.verify();
    }

    @ParameterizedTest
    @CsvSource({
        "404, account-not-found,  ACCOUNT_NOT_FOUND",
        "409, account-state,      ACCOUNT_NOT_ACTIVE",
        "409, currency-mismatch,  CURRENCY_MISMATCH",
        "409, insufficient-funds, INSUFFICIENT_FUNDS"
    })
    void translatesARefusal(int status, String type, RejectionReason reason) {
        ledgerAnswers(problem(status, type));

        assertThat(client.move(transfer)).contains(reason);
    }

    @ParameterizedTest
    @CsvSource({"401, not-signed-in", "409, concurrent-update", "500, internal-error", "503, anything"})
    void aTemporaryFailureIsNotARefusal(int status, String type) {
        ledgerAnswers(problem(status, type));

        assertThatExceptionOfType(LedgerUnavailableException.class).isThrownBy(() -> client.move(transfer));
    }

    @Test
    void noAnswerIsNotARefusal() {
        ledgerAnswers(withException(new SocketTimeoutException("read timed out")));

        assertThatExceptionOfType(LedgerUnavailableException.class).isThrownBy(() -> client.move(transfer));
    }

    @Test
    void aFailedSignInIsNotARefusal() {
        FakeSignIn.failure = new OAuth2AuthorizationException(new OAuth2Error("keycloak-is-down"));

        assertThatExceptionOfType(LedgerUnavailableException.class).isThrownBy(() -> client.move(transfer));
    }

    @ParameterizedTest
    @CsvSource({"400, invalid-request", "403, not-allowed"})
    void anUnexpectedClientErrorIsNotHidden(int status, String type) {
        ledgerAnswers(problem(status, type));

        assertThatExceptionOfType(HttpClientErrorException.class).isThrownBy(() -> client.move(transfer));
    }

    /** For example a wrong address: a plain 404 must not be read as "account not found". */
    @Test
    void a404WithoutAProblemTypeIsNotARefusal() {
        ledgerAnswers(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.TEXT_HTML).body("<h1>Not here</h1>"));

        assertThatExceptionOfType(HttpClientErrorException.class).isThrownBy(() -> client.move(transfer));
    }
}
