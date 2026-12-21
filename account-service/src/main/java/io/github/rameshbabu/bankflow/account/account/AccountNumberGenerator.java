package io.github.rameshbabu.bankflow.account.account;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Creates random 12-digit account numbers. Random rather than sequential, so nobody can guess
 * the next customer's number or count how many accounts the bank has.
 */
@Component
class AccountNumberGenerator {

    private static final long MIN = 100_000_000_000L;
    private static final long MAX_EXCLUSIVE = 1_000_000_000_000L;

    private final SecureRandom random = new SecureRandom();

    String next() {
        return Long.toString(random.nextLong(MIN, MAX_EXCLUSIVE));
    }
}
