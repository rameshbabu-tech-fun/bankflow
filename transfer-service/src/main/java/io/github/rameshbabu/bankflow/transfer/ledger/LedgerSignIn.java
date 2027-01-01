package io.github.rameshbabu.bankflow.transfer.ledger;

import java.time.Duration;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Signs this service in at Keycloak with its own name and secret (OAuth2 "client credentials"), because
 * customers may not call the ledger themselves. The token is kept and used for all customers until it expires.
 */
@Component
class LedgerSignIn {

    private static final String REGISTRATION = "ledger"; // in application.yml

    /** Short, because signing in is part of the time that one attempt to move the money may take. */
    private static final HttpClientSettings TIMEOUTS =
            HttpClientSettings.defaults().withTimeouts(Duration.ofSeconds(1), Duration.ofSeconds(2));

    /** The token belongs to the service and not to the customer whose request is running. */
    private static final Authentication THIS_SERVICE = new AnonymousAuthenticationToken(
            "transfer-service", "transfer-service", AuthorityUtils.createAuthorityList("ROLE_SERVICE"));

    private final OAuth2ClientHttpRequestInterceptor interceptor;

    LedgerSignIn(ClientRegistrationRepository registrations, OAuth2AuthorizedClientService tokens) {
        var keycloak = new RestClientClientCredentialsTokenResponseClient();
        keycloak.setRestClient(RestClient.builder()
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(TIMEOUTS))
                .configureMessageConverters(converters -> converters
                        .addCustomConverter(new FormHttpMessageConverter())
                        .addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter()))
                .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                .build());

        var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, tokens);
        manager.setAuthorizedClientProvider(OAuth2AuthorizedClientProviderBuilder.builder()
                .clientCredentials(grant -> grant.accessTokenResponseClient(keycloak))
                .build());

        interceptor = new OAuth2ClientHttpRequestInterceptor(manager);
        interceptor.setClientRegistrationIdResolver(request -> REGISTRATION);
        interceptor.setPrincipalResolver(request -> THIS_SERVICE);
        // If the ledger refuses the token, forget it, so the next attempt gets a new one.
        interceptor.setAuthorizationFailureHandler(
                OAuth2ClientHttpRequestInterceptor.authorizationFailureHandler(tokens));
    }

    /** Adds the token to every request to the ledger. */
    ClientHttpRequestInterceptor interceptor() {
        return interceptor;
    }
}
