package io.springagentops.github;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class FixedWindowGitHubWebhookRateLimiter implements GitHubWebhookRateLimiter {
    private final int limit;
    private final Duration window;
    private final ConcurrentMap<String, Counter> counters = new ConcurrentHashMap<>();

    public FixedWindowGitHubWebhookRateLimiter(int limit, Duration window) {
        if (limit < 1 || window == null || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("rate limit and window must be positive");
        }
        this.limit = limit;
        this.window = window;
    }

    @Override
    public boolean allow(String clientKey, Instant now) {
        String key = clientKey == null || clientKey.isBlank() ? "unknown" : clientKey;
        Counter counter = counters.computeIfAbsent(key, ignored -> new Counter(now));
        synchronized (counter) {
            if (!now.isBefore(counter.startedAt.plus(window))) {
                counter.startedAt = now;
                counter.count = 0;
            }
            if (counter.count >= limit) return false;
            counter.count++;
            return true;
        }
    }

    private static final class Counter {
        private Instant startedAt;
        private int count;
        private Counter(Instant startedAt) {
            this.startedAt = startedAt;
        }
    }
}
