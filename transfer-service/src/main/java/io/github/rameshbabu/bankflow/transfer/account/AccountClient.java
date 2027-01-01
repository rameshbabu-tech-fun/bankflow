package io.github.rameshbabu.bankflow.transfer.account;

import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Asks the account-service whose account it is. It passes on the caller's own token, so the account-service
 * shows exactly what this person may see, and this service needs no access to everybody's accounts.
 */
@Component
public class AccountClient {

    private final RestClient http;

    AccountClient(RestClient.Builder builder, @Value("${bankflow.ledger.url}") String url) {
        this.http = builder.baseUrl(url).build();
    }

    /** The only part of the answer that is needed here. */
    record Account(UUID customerId) {}

    /**
     * The customer who owns the account, or empty if the caller cannot see such an account.
     *
     * @throws AccountsUnavailableException if there was no clear answer
     */
    public Optional<UUID> ownerOf(String accountNumber) {
        try {
            return Optional.ofNullable(http.get()
                            .uri("/api/v1/accounts/{number}", accountNumber)
                            .headers(AccountClient::signInAsTheCaller)
                            .retrieve()
                            .body(Account.class))
                    .map(Account::customerId);
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (ResourceAccessException | HttpServerErrorException ex) {
            throw new AccountsUnavailableException(ex);
        }
    }

    private static void signInAsTheCaller(HttpHeaders headers) {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken caller) {
            headers.setBearerAuth(caller.getToken().getTokenValue());
        }
    }
}
