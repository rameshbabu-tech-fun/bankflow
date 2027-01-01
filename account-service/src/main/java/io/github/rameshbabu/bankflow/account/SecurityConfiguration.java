package io.github.rameshbabu.bankflow.account;

import io.github.rameshbabu.bankflow.web.ApiSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;

/**
 * Who may call what. That customers reach only their own accounts is not visible in the address, so the
 * services check it.
 */
@Configuration(proxyBeanMethods = false)
@Import(ApiSecurity.class)
public class SecurityConfiguration {

    @Bean
    ApiSecurity.Rules rules() {
        return requests -> requests
                // Only the transfer-service moves money. A person, even an admin, would get around its limits.
                .requestMatchers("/api/v1/ledger/**").hasRole("SERVICE")
                // Customers can block an account in an emergency, but only the bank can release it.
                .requestMatchers(HttpMethod.POST, "/api/v1/accounts/*/unfreeze").hasRole("ADMIN")
                .requestMatchers("/api/v1/accounts/**").hasAnyRole("CUSTOMER", "ADMIN");
    }
}
