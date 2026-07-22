package io.springagentops.evaluation;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops.evaluation")
public final class EvaluationProperties {
    private int maxConcurrency = 16;
    private int maxCases = 10_000;
    private int maxTimeoutSeconds = 300;
    private int maxResponseBytes = 1_048_576;
    private long maxRunTokens = 1_000_000;
    private long maxRunCostMicros = 100_000_000;
    private int maxAttempts = 5;
    private Duration leaseDuration = Duration.ofSeconds(30);
    private Set<String> allowedLoopbackHosts = new LinkedHashSet<>();

    public static EvaluationProperties defaults() { return new EvaluationProperties(); }
    public int maxConcurrency() { return maxConcurrency; }
    public int maxCases() { return maxCases; }
    public int maxTimeoutSeconds() { return maxTimeoutSeconds; }
    public int maxResponseBytes() { return maxResponseBytes; }
    public long maxRunTokens() { return maxRunTokens; }
    public long maxRunCostMicros() { return maxRunCostMicros; }
    public int maxAttempts() { return maxAttempts; }
    public Duration leaseDuration() { return leaseDuration; }
    public Set<String> allowedLoopbackHosts() { return Set.copyOf(allowedLoopbackHosts); }

    public int getMaxConcurrency() { return maxConcurrency; }
    public void setMaxConcurrency(int value) { maxConcurrency = value; }
    public int getMaxCases() { return maxCases; }
    public void setMaxCases(int value) { maxCases = value; }
    public int getMaxTimeoutSeconds() { return maxTimeoutSeconds; }
    public void setMaxTimeoutSeconds(int value) { maxTimeoutSeconds = value; }
    public int getMaxResponseBytes() { return maxResponseBytes; }
    public void setMaxResponseBytes(int value) { maxResponseBytes = value; }
    public long getMaxRunTokens() { return maxRunTokens; }
    public void setMaxRunTokens(long value) { maxRunTokens = value; }
    public long getMaxRunCostMicros() { return maxRunCostMicros; }
    public void setMaxRunCostMicros(long value) { maxRunCostMicros = value; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int value) { maxAttempts = value; }
    public Duration getLeaseDuration() { return leaseDuration; }
    public void setLeaseDuration(Duration value) { leaseDuration = value; }
    public Set<String> getAllowedLoopbackHosts() { return allowedLoopbackHosts; }
    public void setAllowedLoopbackHosts(Set<String> value) {
        allowedLoopbackHosts = value == null ? new LinkedHashSet<>() : new LinkedHashSet<>(value);
    }
}
