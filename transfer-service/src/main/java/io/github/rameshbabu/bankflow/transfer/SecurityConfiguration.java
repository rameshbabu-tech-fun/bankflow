package io.github.rameshbabu.bankflow.transfer;

import io.github.rameshbabu.bankflow.web.ApiSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;

/** Who may call what. Whose account and whose transfer it is, {@code TransferService} checks. */
@Configuration(proxyBeanMethods = false)
@Import(ApiSecurity.class)
public class SecurityConfiguration {

    @Bean
    ApiSecurity.Rules rules() {
        return requests -> requests
                .requestMatchers(HttpMethod.POST, "/api/v1/transfers").hasRole("CUSTOMER")
                .requestMatchers("/api/v1/transfers/**").hasAnyRole("CUSTOMER", "ADMIN");
    }
}
