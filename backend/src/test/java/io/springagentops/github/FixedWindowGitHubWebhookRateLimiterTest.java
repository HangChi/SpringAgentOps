package io.springagentops.github;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class FixedWindowGitHubWebhookRateLimiterTest {

    @Test
    void limitsEachClientAndStartsAFreshWindow() {
        FixedWindowGitHubWebhookRateLimiter limiter =
                new FixedWindowGitHubWebhookRateLimiter(2, Duration.ofMinutes(1));
        Instant start = Instant.parse("2026-07-26T03:00:00Z");

        assertThat(limiter.allow("192.0.2.1", start)).isTrue();
        assertThat(limiter.allow("192.0.2.1", start.plusSeconds(1))).isTrue();
        assertThat(limiter.allow("192.0.2.1", start.plusSeconds(2))).isFalse();
        assertThat(limiter.allow("192.0.2.2", start.plusSeconds(2))).isTrue();
        assertThat(limiter.allow("192.0.2.1", start.plusSeconds(61))).isTrue();
    }
}
