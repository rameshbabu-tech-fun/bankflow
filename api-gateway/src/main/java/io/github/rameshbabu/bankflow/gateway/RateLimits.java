package io.github.rameshbabu.bankflow.gateway;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How many requests one user may send, from {@code application.yml}.
 *
 * @param allRequests everything a user sends
 * @param newTransfers counted on top, only for requests that make a transfer
 */
@Validated
@ConfigurationProperties("bankflow.rate-limits")
record RateLimits(@NotNull @Valid Limit allRequests, @NotNull @Valid Limit newTransfers) {

    record Limit(@Positive long requests, @NotNull @DurationMin(seconds = 1) Duration per) {}
}
