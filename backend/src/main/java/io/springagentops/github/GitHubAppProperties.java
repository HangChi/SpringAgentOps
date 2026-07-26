package io.springagentops.github;

import java.net.URI;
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
    private URI prCheckApiBase = URI.create("https://api.github.com");
    private URI prCheckDetailsBase = URI.create("https://springagentops.example");
    private Duration prCheckTimeout = Duration.ofSeconds(10);
    private int prCheckGithubAttempts = 3;
    private int prCheckRecoveryBatch = 100;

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
    public URI prCheckApiBase() { return prCheckApiBase; }
    public URI prCheckDetailsBase() { return prCheckDetailsBase; }
    public Duration prCheckTimeout() { return prCheckTimeout; }
    public int prCheckGithubAttempts() { return prCheckGithubAttempts; }
    public int prCheckRecoveryBatch() { return prCheckRecoveryBatch; }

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

    public void setPrCheckApiBase(URI value) {
        prCheckApiBase = httpsOrLoopback(value, "prCheckApiBase");
    }

    public void setPrCheckDetailsBase(URI value) {
        prCheckDetailsBase = httpsOrLoopback(value, "prCheckDetailsBase");
    }

    public void setPrCheckTimeout(Duration value) {
        if (value == null || value.isNegative() || value.isZero()
                || value.compareTo(Duration.ofMinutes(1)) > 0) {
            throw new IllegalArgumentException("prCheckTimeout must be between 1 ms and 1 minute");
        }
        prCheckTimeout = value;
    }

    public void setPrCheckGithubAttempts(int value) {
        if (value < 1 || value > 10) {
            throw new IllegalArgumentException("prCheckGithubAttempts must be between 1 and 10");
        }
        prCheckGithubAttempts = value;
    }

    public void setPrCheckRecoveryBatch(int value) {
        if (value < 1 || value > 1000) {
            throw new IllegalArgumentException("prCheckRecoveryBatch must be between 1 and 1000");
        }
        prCheckRecoveryBatch = value;
    }

    private static URI httpsOrLoopback(URI value, String name) {
        if (value == null || value.getHost() == null
                || (!"https".equalsIgnoreCase(value.getScheme())
                && !("http".equalsIgnoreCase(value.getScheme())
                && ("localhost".equalsIgnoreCase(value.getHost())
                || "127.0.0.1".equals(value.getHost()))))) {
            throw new IllegalArgumentException(name + " must be HTTPS or loopback HTTP");
        }
        return value;
    }

    public static GitHubAppProperties defaults() {
        return new GitHubAppProperties();
    }
}
