package io.github.rameshbabu.bankflow.transfer.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.github.rameshbabu.bankflow.transfer.SignedIn;
import java.net.SocketTimeoutException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.restclient.test.autoconfigure.RestClientTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.HttpClientErrorException;

/** The question to the account-service, and what each of its answers means. The account-service is a mock. */
@RestClientTest(components = AccountClient.class, properties = "bankflow.ledger.url=http://accounts")
@SignedIn(role = "CUSTOMER", customerId = SignedIn.ADA)
class AccountClientTest {

    private static final String NUMBER = "100000000001";

    @Autowired
    private AccountClient client;

    @Autowired
    private MockRestServiceServer accounts;

    private void accountServiceAnswers(ResponseCreator answer) {
        accounts.expect(requestTo("http://accounts/api/v1/accounts/" + NUMBER)).andRespond(answer);
    }

    @Test
    void asksWithTheTokenOfTheCaller() {
        accounts.expect(requestTo("http://accounts/api/v1/accounts/" + NUMBER))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess("""
                        {"accountNumber": "%s", "customerId": "%s", "balance": 2500.00}
                        """.formatted(NUMBER, SignedIn.ADA), MediaType.APPLICATION_JSON));

        assertThat(client.ownerOf(NUMBER)).contains(UUID.fromString(SignedIn.ADA));
        accounts.verify();
    }

    @Test
    void anAccountTheCallerCannotSeeHasNoOwner() {
        accountServiceAnswers(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.ownerOf(NUMBER)).isEmpty();
    }

    @Test
    void aServerErrorIsNotAnAnswer() {
        accountServiceAnswers(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatExceptionOfType(AccountsUnavailableException.class).isThrownBy(() -> client.ownerOf(NUMBER));
    }

    @Test
    void aTimeoutIsNotAnAnswer() {
        accountServiceAnswers(withException(new SocketTimeoutException("read timed out")));

        assertThatExceptionOfType(AccountsUnavailableException.class).isThrownBy(() -> client.ownerOf(NUMBER));
    }

    @Test
    void anUnexpectedClientErrorIsNotHidden() {
        accountServiceAnswers(withStatus(HttpStatus.FORBIDDEN));

        assertThatExceptionOfType(HttpClientErrorException.class).isThrownBy(() -> client.ownerOf(NUMBER));
    }
}
