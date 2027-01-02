package io.github.rameshbabu.bankflow.gateway;

import io.github.rameshbabu.bankflow.web.ApiSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Lets people in, and nobody else. The finer rules stay in the services, which check every token again. The
 * ledger is not on the list, so it cannot be reached from outside at all.
 */
@Configuration(proxyBeanMethods = false)
@Import(ApiSecurity.class)
public class SecurityConfiguration {

    @Bean
    ApiSecurity.Rules rules() {
        return requests -> requests
                .requestMatchers("/api/v1/accounts/**", "/api/v1/transfers/**")
                .hasAnyRole("CUSTOMER", "ADMIN");
    }
}
