package io.github.rameshbabu.bankflow.transfer.ledger;

import io.github.rameshbabu.bankflow.transfer.transfer.RejectionReason;
import io.github.rameshbabu.bankflow.transfer.transfer.Transfer;
import io.github.rameshbabu.bankflow.web.ProblemDetailsHandler;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Asks the ledger in the account-service to move money, signed in as this service. Timeouts are set in
 * {@code application.yml}.
 */
@Component
public class LedgerClient {

    private static final String CONCURRENT_UPDATE = "concurrent-update";

    /** The ledger's refusals, by the {@code type} of its Problem Details answer. */
    private static final Map<String, RejectionReason> REFUSALS = Map.of(
            "account-not-found", RejectionReason.ACCOUNT_NOT_FOUND,
            "account-state", RejectionReason.ACCOUNT_NOT_ACTIVE,
            "currency-mismatch", RejectionReason.CURRENCY_MISMATCH,
            "insufficient-funds", RejectionReason.INSUFFICIENT_FUNDS);

    private final RestClient http;

    LedgerClient(RestClient.Builder builder, @Value("${bankflow.ledger.url}") String url, LedgerSignIn signIn) {
        this.http = builder.baseUrl(url).requestInterceptor(signIn.interceptor()).build();
    }

    /** What the ledger expects as the body of {@code POST /api/v1/ledger/transfers}. */
    record LedgerTransfer(
            String fromAccountNumber, String toAccountNumber, BigDecimal amount, String currency, String description) {}

    /**
     * Moves the money. The transfer's id is the idempotency key, so asking again never moves it twice.
     *
     * @return empty if the money moved, otherwise why the ledger refused
     * @throws LedgerUnavailableException if there was no clear answer
     */
    public Optional<RejectionReason> move(Transfer transfer) {
        try {
            http.post()
                    .uri("/api/v1/ledger/transfers")
                    .header("Idempotency-Key", transfer.getId().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new LedgerTransfer(
                            transfer.getFromAccountNumber(),
                            transfer.getToAccountNumber(),
                            transfer.getAmount().amount(),
                            transfer.getAmount().currency().getCurrencyCode(),
                            transfer.getDescription()))
                    .retrieve()
                    .toBodilessEntity();
            return Optional.empty();
        } catch (ResourceAccessException
                | HttpServerErrorException
                | HttpClientErrorException.Unauthorized // the next attempt signs in again
                | OAuth2AuthorizationException ex) { // no token from Keycloak, so the ledger was not even asked
            throw new LedgerUnavailableException(ex);
        } catch (HttpClientErrorException ex) {
            return Optional.of(refusal(ex));
        }
    }

    /** Any other 4xx means that the two services disagree about the API: a bug, so it is not hidden. */
    private static RejectionReason refusal(HttpClientErrorException ex) {
        String type = problemType(ex);
        if (type.equals(CONCURRENT_UPDATE)) { // the accounts were too busy; nothing moved
            throw new LedgerUnavailableException(ex);
        }
        RejectionReason reason = REFUSALS.get(type);
        if (reason == null) {
            throw ex;
        }
        return reason;
    }

    private static String problemType(HttpClientErrorException ex) {
        MediaType contentType = ex.getResponseHeaders() == null ? null : ex.getResponseHeaders().getContentType();
        if (!MediaType.APPLICATION_PROBLEM_JSON.equalsTypeAndSubtype(contentType)) {
            return "";
        }
        ProblemDetail problem = ex.getResponseBodyAs(ProblemDetail.class);
        return problem == null || problem.getType() == null
                ? ""
                : problem.getType().toString().replace(ProblemDetailsHandler.TYPE_PREFIX, "");
    }
}
