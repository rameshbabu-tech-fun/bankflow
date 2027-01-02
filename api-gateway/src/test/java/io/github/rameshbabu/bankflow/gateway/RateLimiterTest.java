package io.github.rameshbabu.bankflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNoException;

import io.github.bucket4j.TimeMeter;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The counting, with a clock that the tests move forward. */
class RateLimiterTest {

    private final FakeClock clock = new FakeClock();
    private final RateLimiter limiter =
            new RateLimiter(new RateLimits.Limit(10, Duration.ofMinutes(1)), clock);

    private void take(int requests) {
        for (int i = 0; i < requests; i++) {
            limiter.take("ada");
        }
    }

    private void expectRefusal(long retryAfterSeconds) {
        assertThatExceptionOfType(TooManyRequestsException.class)
                .isThrownBy(() -> limiter.take("ada"))
                .satisfies(ex -> assertThat(ex.retryAfterSeconds()).isEqualTo(retryAfterSeconds));
    }

    @Test
    void allowsTheFullNumberAtOnceAndRefusesTheNext() {
        take(10);

        expectRefusal(6);
    }

    @Test
    void oneMoreIsPossibleAfterTheTimeItNames() {
        take(10);
        clock.forward(Duration.ofMillis(5_500));
        expectRefusal(1); // half a second, rounded up

        clock.forward(Duration.ofMillis(500));
        take(1);
        expectRefusal(6);
    }

    @Test
    void aRefusedRequestDoesNotMakeTheWaitLonger() {
        take(10);
        for (int i = 0; i < 20; i++) {
            expectRefusal(6);
        }
    }

    @Test
    void afterTheWholeTimeTheFullNumberIsPossibleAgainButNotMore() {
        take(10);
        clock.forward(Duration.ofHours(1));

        take(10);
        expectRefusal(6);
    }

    @Test
    void usersDoNotAffectEachOther() {
        take(10);

        assertThatNoException().isThrownBy(() -> limiter.take("alan"));
    }

    private static class FakeClock implements TimeMeter {

        private long now;

        void forward(Duration time) {
            now += time.toNanos();
        }

        @Override
        public long currentTimeNanos() {
            return now;
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }
    }
}
