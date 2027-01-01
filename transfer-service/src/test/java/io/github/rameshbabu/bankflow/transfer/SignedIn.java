package io.github.rameshbabu.bankflow.transfer;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.test.context.support.WithSecurityContext;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

/**
 * Runs a test, or all tests of a class, as if this user had sent a valid access token. Checking real tokens is
 * the job of {@code KeycloakIT}.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Inherited // so the *PostgresIT classes are signed in like the H2 tests they extend
@WithSecurityContext(factory = SignedIn.Factory.class)
public @interface SignedIn {

    String ADA = "11111111-1111-1111-1111-111111111111";
    String ALAN = "22222222-2222-2222-2222-222222222222";

    /** CUSTOMER, ADMIN or SERVICE. */
    String role();

    /** Only for customers. */
    String customerId() default "";

    class Factory implements WithSecurityContextFactory<SignedIn> {

        @Override
        public SecurityContext createSecurityContext(SignedIn user) {
            Jwt.Builder token = Jwt.withTokenValue("test-token")
                    .header("alg", "none")
                    .subject("test-user")
                    .claim("realm_access", Map.of("roles", List.of(user.role())));
            if (!user.customerId().isEmpty()) {
                token.claim("customer_id", user.customerId());
            }
            return new SecurityContextImpl(new JwtAuthenticationToken(
                    token.build(), AuthorityUtils.createAuthorityList("ROLE_" + user.role())));
        }
    }
}
