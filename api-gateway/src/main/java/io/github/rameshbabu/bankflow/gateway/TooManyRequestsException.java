package io.github.rameshbabu.bankflow.gateway;

import java.time.Duration;

/** The user has used up a rate limit and can go on after {@link #retryAfterSeconds()}. */
class TooManyRequestsException extends RuntimeException {

    private final Duration retryAfter;

    TooManyRequestsException(Duration retryAfter) {
        super("Too many requests, the next one is possible in " + retryAfter);
        this.retryAfter = retryAfter;
    }

    /** In whole seconds, rounded up, because a client that comes too early would be refused again. */
    long retryAfterSeconds() {
        return retryAfter.plusNanos(999_999_999).toSeconds();
    }
}
