package io.github.arianshi.hdb.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class TokenBucketTest {

    /** A clock the test moves by hand. */
    static final class ManualClock extends Clock {
        private Instant now = Instant.parse("2026-12-15T04:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void burstThenRefusal() {
        TokenBucket bucket = new TokenBucket(3, new ManualClock());

        assertThat(bucket.tryConsume()).isTrue();
        assertThat(bucket.tryConsume()).isTrue();
        assertThat(bucket.tryConsume()).isTrue();
        assertThat(bucket.tryConsume()).isFalse();
    }

    @Test
    void refillsAtTheRateItWasSetFor() {
        ManualClock clock = new ManualClock();
        TokenBucket bucket = new TokenBucket(60, clock); // one token a second
        for (int i = 0; i < 60; i++) {
            bucket.tryConsume();
        }
        assertThat(bucket.tryConsume()).isFalse();

        clock.advance(Duration.ofMillis(999));
        assertThat(bucket.tryConsume()).isFalse();
        clock.advance(Duration.ofMillis(1));
        assertThat(bucket.tryConsume()).isTrue();
    }

    @Test
    void neverFillsAboveCapacity() {
        ManualClock clock = new ManualClock();
        TokenBucket bucket = new TokenBucket(3, clock);
        clock.advance(Duration.ofHours(1));

        int granted = 0;
        while (bucket.tryConsume()) {
            granted++;
        }
        assertThat(granted).isEqualTo(3);
    }

    @Test
    void retryAfterIsAtLeastOneSecond() {
        ManualClock clock = new ManualClock();
        TokenBucket bucket = new TokenBucket(60, clock);
        assertThat(bucket.secondsUntilToken()).isZero();
        for (int i = 0; i < 60; i++) {
            bucket.tryConsume();
        }

        assertThat(bucket.secondsUntilToken()).isEqualTo(1);
    }

    @Test
    void idleBucketIsFull() {
        ManualClock clock = new ManualClock();
        TokenBucket bucket = new TokenBucket(5, clock);
        bucket.tryConsume();
        assertThat(bucket.isFull()).isFalse();

        clock.advance(Duration.ofMinutes(1));
        assertThat(bucket.isFull()).isTrue();
    }
}
