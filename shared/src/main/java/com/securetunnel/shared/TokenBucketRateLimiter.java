package com.securetunnel.shared;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Token-bucket rate limiter using atomics (lock-free).
 *
 * Tokens are added at a fixed rate (tokensPerSecond). Consumers call
 * {@link #tryConsume(long)} which returns true only if enough tokens
 * are available, enforcing a bandwidth or request-rate limit.
 */
public class TokenBucketRateLimiter {

    private final long capacity;
    private final long tokensPerSecond;
    private final AtomicLong availableTokens;
    private final AtomicLong lastRefillNanos;

    /**
     * @param capacity        maximum tokens the bucket can hold
     * @param tokensPerSecond tokens added per second (refill rate)
     */
    public TokenBucketRateLimiter(long capacity, long tokensPerSecond) {
        this.capacity = capacity;
        this.tokensPerSecond = tokensPerSecond;
        this.availableTokens = new AtomicLong(capacity);
        this.lastRefillNanos = new AtomicLong(System.nanoTime());
    }

    /**
     * Attempts to consume the requested number of tokens.
     * Automatically refills tokens based on elapsed time since last refill.
     *
     * @param tokens number of tokens (bytes) to consume
     * @return true if tokens were available and consumed; false if rate-limited
     */
    public boolean tryConsume(long tokens) {
        refill();
        while (true) {
            long current = availableTokens.get();
            if (current < tokens) {
                return false;
            }
            if (availableTokens.compareAndSet(current, current - tokens)) {
                return true;
            }
            // CAS failed, retry
        }
    }

    /**
     * Returns the number of currently available tokens (approximate).
     */
    public long getAvailableTokens() {
        refill();
        return availableTokens.get();
    }

    /**
     * Returns the maximum capacity of this bucket.
     */
    public long getCapacity() {
        return capacity;
    }

    /**
     * Returns the refill rate in tokens per second.
     */
    public long getTokensPerSecond() {
        return tokensPerSecond;
    }

    private void refill() {
        long now = System.nanoTime();
        long last = lastRefillNanos.get();
        long elapsedNanos = now - last;

        if (elapsedNanos <= 0) return;

        long newTokens = (elapsedNanos * tokensPerSecond) / 1_000_000_000L;
        if (newTokens <= 0) return;

        if (lastRefillNanos.compareAndSet(last, now)) {
            long current = availableTokens.get();
            long updated = Math.min(capacity, current + newTokens);
            availableTokens.set(updated);
        }
    }
}
