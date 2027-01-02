package io.github.rameshbabu.bankflow.gateway;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import java.security.Principal;
import java.time.Duration;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.HandlerFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * Stops a user who sends too many requests, before they reach a service.
 *
 * <p>Each user has a bucket of tokens. A request takes one, and the bucket refills evenly: with 10 per minute,
 * 10 requests can come at once, and after that one every 6 seconds. The buckets are in memory, so each running
 * gateway counts for itself.
 */
class RateLimiter implements HandlerFilterFunction<ServerResponse, ServerResponse> {

    private final RateLimits.Limit limit;
    private final TimeMeter clock;
    private final Cache<String, Bucket> buckets;

    RateLimiter(RateLimits.Limit limit) {
        this(limit, TimeMeter.SYSTEM_NANOTIME);
    }

    RateLimiter(RateLimits.Limit limit, TimeMeter clock) {
        this.limit = limit;
        this.clock = clock;
        // After this time without a request a bucket is full again, the same as a new one, so it can be forgotten.
        this.buckets = Caffeine.newBuilder()
                .expireAfterAccess(limit.per())
                .ticker(clock::currentTimeNanos)
                .build();
    }

    /** The user is always known here, because requests without a valid token do not get this far. */
    @Override
    public ServerResponse filter(ServerRequest request, HandlerFunction<ServerResponse> next) throws Exception {
        take(request.principal().map(Principal::getName).orElseThrow());
        return next.handle(request);
    }

    /** @throws TooManyRequestsException if this user has to wait */
    void take(String user) {
        ConsumptionProbe answer = buckets.get(user, name -> newBucket()).tryConsumeAndReturnRemaining(1);
        if (!answer.isConsumed()) {
            throw new TooManyRequestsException(Duration.ofNanos(answer.getNanosToWaitForRefill()));
        }
    }

    private Bucket newBucket() {
        return Bucket.builder()
                .addLimit(size -> size.capacity(limit.requests()).refillGreedy(limit.requests(), limit.per()))
                .withCustomTimePrecision(clock)
                .build();
    }
}
