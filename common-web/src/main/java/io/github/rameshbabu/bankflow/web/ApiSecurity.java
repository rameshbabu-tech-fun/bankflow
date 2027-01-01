package io.github.rameshbabu.bankflow.web;

import jakarta.servlet.DispatcherType;
import java.util.Collection;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The sign-in checks shared by the REST services: every request needs an access token from Keycloak.
 *
 * <p>A service imports this class and adds one {@link Rules} bean that says which role may call what. Anything
 * the rules do not mention is refused. Spring Boot creates the part that checks a token's signature, issuer,
 * expiry and audience, from {@code spring.security.oauth2.resourceserver.jwt} in {@code application.yml}.
 */
@Configuration(proxyBeanMethods = false)
public class ApiSecurity {

    /** Which role may call which address of a service. */
    @FunctionalInterface
    public interface Rules
            extends Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> {}

    /** Errors go to the same place as all others, {@link ProblemDetailsHandler}, so they have the same shape. */
    @Bean
    SecurityFilterChain apiSecurity(
            HttpSecurity http, Rules rules, @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
        AuthenticationEntryPoint notSignedIn = notSignedIn(errors);
        AccessDeniedHandler notAllowed =
                (request, response, ex) -> errors.resolveException(request, response, null, ex);

        return http
                // No cookies and no session: each request brings its token, so there is nothing for CSRF to abuse.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> {
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    requests.requestMatchers("/actuator/health/**", "/actuator/info").permitAll();
                    rules.customize(requests);
                    requests.anyRequest().denyAll();
                })
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(rolesOfKeycloak()))
                        .authenticationEntryPoint(notSignedIn)
                        .accessDeniedHandler(notAllowed)
                        .withObjectPostProcessor(reportKeycloakFailures(errors, notSignedIn)))
                .exceptionHandling(handling ->
                        handling.authenticationEntryPoint(notSignedIn).accessDeniedHandler(notAllowed))
                .build();
    }

    /** Lets the browser open the H2 console, which has a login page of its own. Only where it is switched on. */
    @Bean
    @Order(1)
    @ConditionalOnProperty("spring.h2.console.enabled")
    SecurityFilterChain h2ConsoleSecurity(HttpSecurity http) {
        return http.securityMatcher("/h2-console/**")
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin))
                .build();
    }

    /** Spring's own entry point adds the standard {@code WWW-Authenticate} header; the handler adds the body. */
    private static AuthenticationEntryPoint notSignedIn(HandlerExceptionResolver errors) {
        AuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (request, response, ex) -> {
            bearer.commence(request, response, ex);
            errors.resolveException(request, response, null, ex);
        };
    }

    /** If Keycloak's keys cannot be loaded, the token may be fine: that is our failure (503), not a bad token. */
    private static ObjectPostProcessor<BearerTokenAuthenticationFilter> reportKeycloakFailures(
            HandlerExceptionResolver errors, AuthenticationEntryPoint notSignedIn) {
        return new ObjectPostProcessor<>() {
            @Override
            public <F extends BearerTokenAuthenticationFilter> F postProcess(F filter) {
                filter.setAuthenticationFailureHandler((request, response, ex) -> {
                    if (ex instanceof AuthenticationServiceException) {
                        errors.resolveException(request, response, null, ex);
                    } else {
                        notSignedIn.commence(request, response, ex);
                    }
                });
                return filter;
            }
        };
    }

    /** Turns the role CUSTOMER of Keycloak into what {@code hasRole("CUSTOMER")} looks for. */
    private static JwtAuthenticationConverter rolesOfKeycloak() {
        Converter<Jwt, Collection<GrantedAuthority>> roles = token -> Caller.roles(token).stream()
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}
