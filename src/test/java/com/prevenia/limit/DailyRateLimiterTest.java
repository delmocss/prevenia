package com.prevenia.limit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class DailyRateLimiterTest {

    /** Reloj que se puede mover a mano. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advanceSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            // Igual que un reloj real: mismo instante, otra zona. Comparte el instante actual con este reloj.
            MutableClock self = this;
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId other) {
                    return self.withZone(other);
                }

                @Override
                public Instant instant() {
                    return self.instant();
                }
            };
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static RateLimitProperties props(int perDay, int maxClients) {
        return new RateLimitProperties(perDay, false, "UTC", maxClients);
    }

    @Test
    void allowsUpToTheLimitAndThenRejects() {
        DailyRateLimiter limiter = new DailyRateLimiter(new MutableClock(Instant.parse("2026-12-11T10:00:00Z")),
                props(3, 100));

        assertThat(limiter.tryAcquire("1.1.1.1").remaining()).isEqualTo(2);
        assertThat(limiter.tryAcquire("1.1.1.1").remaining()).isEqualTo(1);
        assertThat(limiter.tryAcquire("1.1.1.1").remaining()).isZero();
        DailyRateLimiter.Decision rejected = limiter.tryAcquire("1.1.1.1");

        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.remaining()).isZero();
    }

    @Test
    void eachClientHasItsOwnQuota() {
        DailyRateLimiter limiter = new DailyRateLimiter(new MutableClock(Instant.parse("2026-12-11T10:00:00Z")),
                props(1, 100));

        assertThat(limiter.tryAcquire("1.1.1.1").allowed()).isTrue();
        assertThat(limiter.tryAcquire("1.1.1.1").allowed()).isFalse();
        assertThat(limiter.tryAcquire("2.2.2.2").allowed()).isTrue();
    }

    @Test
    void theQuotaResetsAtMidnight() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T23:59:00Z"));
        DailyRateLimiter limiter = new DailyRateLimiter(clock, props(1, 100));
        limiter.tryAcquire("1.1.1.1");
        assertThat(limiter.tryAcquire("1.1.1.1").allowed()).isFalse();

        clock.advanceSeconds(120); // ya es el día siguiente

        assertThat(limiter.tryAcquire("1.1.1.1").allowed()).isTrue();
    }

    @Test
    void retryAfterIsTheTimeLeftUntilMidnight() {
        DailyRateLimiter limiter = new DailyRateLimiter(new MutableClock(Instant.parse("2026-12-11T23:00:00Z")),
                props(1, 100));
        limiter.tryAcquire("1.1.1.1");

        assertThat(limiter.tryAcquire("1.1.1.1").retryAfterSeconds()).isEqualTo(3600);
    }

    @Test
    void midnightFollowsTheConfiguredTimeZone() {
        // 23:30 UTC ya es 00:30 del día siguiente en Madrid (invierno, UTC+1).
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T22:30:00Z"));
        DailyRateLimiter limiter = new DailyRateLimiter(clock, new RateLimitProperties(1, false, "Europe/Madrid", 100));
        limiter.tryAcquire("1.1.1.1");
        assertThat(limiter.tryAcquire("1.1.1.1").allowed()).isFalse();

        clock.advanceSeconds(3600); // 23:30 UTC = 00:30 en Madrid: día nuevo

        assertThat(limiter.tryAcquire("1.1.1.1").allowed()).isTrue();
    }

    @Test
    void whenTheTableIsFullNewClientsAreRejectedButKnownOnesKeepWorking() {
        DailyRateLimiter limiter = new DailyRateLimiter(new MutableClock(Instant.parse("2026-12-11T10:00:00Z")),
                props(5, 2));
        limiter.tryAcquire("a");
        limiter.tryAcquire("b");

        assertThat(limiter.tryAcquire("c").allowed()).isFalse();
        assertThat(limiter.tryAcquire("a").allowed()).isTrue();
    }
}
