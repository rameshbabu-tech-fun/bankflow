package io.github.rameshbabu.bankflow.web;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Who is asking, as far as the business rules care. Read from the access token, which Spring Security has
 * already checked.
 *
 * @param customerId the customer who is signed in, or null for bank staff and for other services
 * @param admin whether this is bank staff, who may see every customer's data
 */
public record Caller(UUID customerId, boolean admin) {

    private static final String ADMIN = "ADMIN";

    public static Caller from(Jwt token) {
        return new Caller(customerId(token), roles(token).contains(ADMIN));
    }

    /** Whether the caller may see and use something that belongs to this customer. */
    public boolean mayAccess(UUID ownerId) {
        return admin || isCustomer(ownerId);
    }

    /** Whether the caller is this customer in person. False for an unknown (null) owner. */
    public boolean isCustomer(UUID ownerId) {
        return customerId != null && customerId.equals(ownerId);
    }

    /** Keycloak puts the roles into the token as {@code "realm_access": {"roles": ["CUSTOMER"]}}. */
    static List<String> roles(Jwt token) {
        if (token.getClaim("realm_access") instanceof Map<?, ?> access
                && access.get("roles") instanceof Collection<?> roles) {
            return roles.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    /** A value that is not a UUID can only be a mistake in Keycloak. Such a user owns nothing. */
    private static UUID customerId(Jwt token) {
        if (!(token.getClaim("customer_id") instanceof String id)) {
            return null;
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }
}
