package io.github.arianshi.hdb.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * A token bucket: holds up to {@code perMinute} tokens, refills at {@code perMinute / 60} a second, and each request takes
 * one. An idle bucket fills up, so a client that waits gets its full burst back.
 */
public final class TokenBucket {

    private final double capacity;
    private final double refillPerSecond;
    private final Clock clock;
    private double tokens;
    private Instant last;

    public TokenBucket(int perMinute, Clock clock) {
        if (perMinute < 1) {
            throw new IllegalArgumentException("perMinute must be at least 1");
        }
        this.capacity = perMinute;
        this.refillPerSecond = perMinute / 60.0;
        this.clock = clock;
        this.tokens = capacity;
        this.last = clock.instant();
    }

    /** Takes one token if there is one. */
    public synchronized boolean tryConsume() {
        refill();
        if (tokens >= 1) {
            tokens -= 1;
            return true;
        }
        return false;
    }

    /** Whole seconds until the next token, at least 1 while the bucket is empty, 0 while it has one. */
    public synchronized long secondsUntilToken() {
        refill();
        if (tokens >= 1) {
            return 0;
        }
        return Math.max(1, (long) Math.ceil((1 - tokens) / refillPerSecond));
    }

    /** Whether the bucket has refilled completely; an idle bucket is no longer needed. */
    public synchronized boolean isFull() {
        refill();
        return tokens >= capacity;
    }

    private void refill() {
        Instant now = clock.instant();
        double elapsed = Math.max(0, Duration.between(last, now).toNanos() / 1e9);
        tokens = Math.min(capacity, tokens + elapsed * refillPerSecond);
        last = now;
    }
}
