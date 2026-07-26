package io.springagentops.github;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops.github")
public final class GitHubAppProperties {
    private int maxBodyBytes = 1024 * 1024;
    private Duration deliveryRetention = Duration.ofDays(30);
    private int webhookRateLimit = 300;
    private Duration webhookRateWindow = Duration.ofMinutes(1);
    private Duration tokenRefreshSkew = Duration.ofSeconds(30);
    private int outboxMaxAttempts = 5;

    public GitHubAppProperties() { }

    public GitHubAppProperties(int maxBodyBytes, Duration deliveryRetention,
                               int webhookRateLimit, Duration webhookRateWindow,
                               Duration tokenRefreshSkew, int outboxMaxAttempts) {
        setMaxBodyBytes(maxBodyBytes);
        setDeliveryRetention(deliveryRetention);
        setWebhookRateLimit(webhookRateLimit);
        setWebhookRateWindow(webhookRateWindow);
        setTokenRefreshSkew(tokenRefreshSkew);
        setOutboxMaxAttempts(outboxMaxAttempts);
    }

    public int maxBodyBytes() { return maxBodyBytes; }
    public Duration deliveryRetention() { return deliveryRetention; }
    public int webhookRateLimit() { return webhookRateLimit; }
    public Duration webhookRateWindow() { return webhookRateWindow; }
    public Duration tokenRefreshSkew() { return tokenRefreshSkew; }
    public int outboxMaxAttempts() { return outboxMaxAttempts; }

    public void setMaxBodyBytes(int value) {
        if (value < 1 || value > 25 * 1024 * 1024) {
            throw new IllegalArgumentException("maxBodyBytes must be between 1 and 25 MiB");
        }
        maxBodyBytes = value;
    }

    public void setDeliveryRetention(Duration value) {
        if (value == null || value.compareTo(Duration.ofDays(30)) < 0) {
            throw new IllegalArgumentException("deliveryRetention must be at least 30 days");
        }
        deliveryRetention = value;
    }

    public void setWebhookRateLimit(int value) {
        if (value < 1) throw new IllegalArgumentException("webhookRateLimit must be positive");
        webhookRateLimit = value;
    }

    public void setWebhookRateWindow(Duration value) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("webhookRateWindow must be positive");
        }
        webhookRateWindow = value;
    }

    public void setTokenRefreshSkew(Duration value) {
        if (value == null || value.isNegative()) {
            throw new IllegalArgumentException("tokenRefreshSkew must not be negative");
        }
        tokenRefreshSkew = value;
    }

    public void setOutboxMaxAttempts(int value) {
        if (value < 1) throw new IllegalArgumentException("outboxMaxAttempts must be positive");
        outboxMaxAttempts = value;
    }

    public static GitHubAppProperties defaults() {
        return new GitHubAppProperties();
    }
}
