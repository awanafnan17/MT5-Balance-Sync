package com.sync.mt5balancesync.network;

/**
 * BackoffPolicy calculates progressive exponential backoff delays for network recovery.
 * Recovers cleanly: short backoff -> retry -> longer backoff -> retry -> fail cleanly.
 */
public class BackoffPolicy {

    private final int maxRetries;
    private final long initialDelayMs;
    private final double multiplier;

    public BackoffPolicy() {
        this(3, 1000, 2.0); // 1s, 2s, 4s
    }

    public BackoffPolicy(int maxRetries, long initialDelayMs, double multiplier) {
        this.maxRetries = maxRetries;
        this.initialDelayMs = initialDelayMs;
        this.multiplier = multiplier;
    }

    public boolean canRetry(int attempt) {
        return attempt < maxRetries;
    }

    public long getDelayMs(int attempt) {
        return (long) (initialDelayMs * Math.pow(multiplier, attempt));
    }

    public int getMaxRetries() {
        return maxRetries;
    }
}
