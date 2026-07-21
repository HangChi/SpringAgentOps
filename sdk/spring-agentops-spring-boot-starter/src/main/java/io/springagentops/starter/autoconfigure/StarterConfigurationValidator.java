package io.springagentops.starter.autoconfigure;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.Locale;

import io.springagentops.sdk.internal.QueueFullPolicy;
import org.springframework.core.env.Environment;

final class StarterConfigurationValidator {

    private StarterConfigurationValidator() {
    }

    static ValidatedConfiguration validate(
            SpringAgentOpsProperties properties,
            Environment springEnvironment) {
        String endpointText = require(
                properties.getEndpoint(), "springagentops.endpoint");
        String apiKey = require(properties.getApiKey(), "springagentops.api-key");
        String environment = require(
                properties.getEnvironment(), "springagentops.environment");
        String serviceName = serviceName(properties, springEnvironment);

        requireLength(apiKey, 16, 512, "springagentops.api-key");
        if (apiKey.chars().anyMatch(value -> value < 0x21 || value > 0x7e)) {
            range("springagentops.api-key");
        }
        requireLength(environment, 1, 255, "springagentops.environment");
        requireLength(serviceName, 1, 255, "springagentops.service-name");

        SpringAgentOpsProperties.Export export = properties.getExport();
        requireDuration(export.getInterval(), Duration.ofMillis(100),
                Duration.ofMinutes(10), "springagentops.export.interval");
        requireInt(export.getBatch().getMaxTraces(), 1, 100,
                "springagentops.export.batch.max-traces");
        requireInt(export.getBatch().getMaxSpans(), 1, 5_000,
                "springagentops.export.batch.max-spans");
        requireInt(export.getQueue().getCapacity(), 1, 1_000_000,
                "springagentops.export.queue.capacity");
        if (export.getQueue().getFullPolicy() == null) {
            range("springagentops.export.queue.full-policy");
        }
        requireInt(export.getRetry().getMaxAttempts(), 1, 10,
                "springagentops.export.retry.max-attempts");
        requireDuration(export.getRetry().getInitialBackoff(), Duration.ofMillis(10),
                Duration.ofMinutes(1), "springagentops.export.retry.initial-backoff");
        requireDuration(export.getRetry().getMaxBackoff(),
                export.getRetry().getInitialBackoff(), Duration.ofMinutes(5),
                "springagentops.export.retry.max-backoff");
        double jitter = export.getRetry().getJitter();
        if (!Double.isFinite(jitter) || jitter < 0 || jitter > 1) {
            range("springagentops.export.retry.jitter");
        }
        requireDuration(properties.getShutdownTimeout(), Duration.ZERO,
                Duration.ofSeconds(30), "springagentops.shutdown-timeout");

        URI endpoint = endpoint(endpointText, environment);
        return new ValidatedConfiguration(
                endpoint,
                apiKey,
                environment.trim(),
                serviceName.trim(),
                export.getInterval(),
                export.isGzip(),
                export.getBatch().getMaxTraces(),
                export.getBatch().getMaxSpans(),
                export.getQueue().getCapacity(),
                export.getQueue().getFullPolicy(),
                export.getRetry().getMaxAttempts(),
                export.getRetry().getInitialBackoff(),
                export.getRetry().getMaxBackoff(),
                jitter,
                properties.getShutdownTimeout(),
                properties.getCapture().isContent());
    }

    private static URI endpoint(String value, String environment) {
        URI endpoint;
        try {
            endpoint = new URI(value.trim());
        }
        catch (URISyntaxException exception) {
            throw endpointFailure();
        }
        String scheme = endpoint.getScheme();
        if (scheme == null
                || endpoint.getHost() == null
                || endpoint.getUserInfo() != null
                || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw endpointFailure();
        }
        if (environment.trim().equalsIgnoreCase("production")
                && scheme.equalsIgnoreCase("http")
                && !isLoopback(endpoint.getHost())) {
            throw endpointFailure();
        }
        return endpoint;
    }

    private static boolean isLoopback(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        if (normalized.equals("localhost")
                || normalized.equals("::1")
                || normalized.equals("0:0:0:0:0:0:0:1")) {
            return true;
        }
        if (!normalized.startsWith("127.")) {
            return false;
        }
        String[] parts = normalized.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        try {
            for (String part : parts) {
                int value = Integer.parseInt(part);
                if (value < 0 || value > 255) {
                    return false;
                }
            }
            return true;
        }
        catch (NumberFormatException exception) {
            return false;
        }
    }

    private static String serviceName(
            SpringAgentOpsProperties properties,
            Environment environment) {
        String configured = properties.getServiceName();
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return require(environment.getProperty("spring.application.name"),
                "springagentops.service-name");
    }

    private static String require(String value, String property) {
        if (value == null || value.isBlank()) {
            throw new StarterConfigurationException("ST_CONFIG_REQUIRED", property);
        }
        return value;
    }

    private static void requireLength(
            String value, int minimum, int maximum, String property) {
        int length = value.length();
        if (length < minimum || length > maximum) {
            range(property);
        }
    }

    private static void requireInt(int value, int minimum, int maximum, String property) {
        if (value < minimum || value > maximum) {
            range(property);
        }
    }

    private static void requireDuration(
            Duration value, Duration minimum, Duration maximum, String property) {
        if (value == null || value.compareTo(minimum) < 0 || value.compareTo(maximum) > 0) {
            range(property);
        }
    }

    private static void range(String property) {
        throw new StarterConfigurationException("ST_CONFIG_RANGE", property);
    }

    private static StarterConfigurationException endpointFailure() {
        return new StarterConfigurationException(
                "ST_CONFIG_ENDPOINT", "springagentops.endpoint");
    }

    static final class ValidatedConfiguration {

        private final URI endpoint;
        private final String apiKey;
        private final String environment;
        private final String serviceName;
        private final Duration interval;
        private final boolean gzip;
        private final int maxTraces;
        private final int maxSpans;
        private final int queueCapacity;
        private final QueueFullPolicy queueFullPolicy;
        private final int maxAttempts;
        private final Duration initialBackoff;
        private final Duration maxBackoff;
        private final double jitter;
        private final Duration shutdownTimeout;
        private final boolean captureContent;

        private ValidatedConfiguration(
                URI endpoint,
                String apiKey,
                String environment,
                String serviceName,
                Duration interval,
                boolean gzip,
                int maxTraces,
                int maxSpans,
                int queueCapacity,
                QueueFullPolicy queueFullPolicy,
                int maxAttempts,
                Duration initialBackoff,
                Duration maxBackoff,
                double jitter,
                Duration shutdownTimeout,
                boolean captureContent) {
            this.endpoint = endpoint;
            this.apiKey = apiKey;
            this.environment = environment;
            this.serviceName = serviceName;
            this.interval = interval;
            this.gzip = gzip;
            this.maxTraces = maxTraces;
            this.maxSpans = maxSpans;
            this.queueCapacity = queueCapacity;
            this.queueFullPolicy = queueFullPolicy;
            this.maxAttempts = maxAttempts;
            this.initialBackoff = initialBackoff;
            this.maxBackoff = maxBackoff;
            this.jitter = jitter;
            this.shutdownTimeout = shutdownTimeout;
            this.captureContent = captureContent;
        }

        URI endpoint() { return endpoint; }
        String apiKey() { return apiKey; }
        String environment() { return environment; }
        String serviceName() { return serviceName; }
        Duration interval() { return interval; }
        boolean gzip() { return gzip; }
        int maxTraces() { return maxTraces; }
        int maxSpans() { return maxSpans; }
        int queueCapacity() { return queueCapacity; }
        QueueFullPolicy queueFullPolicy() { return queueFullPolicy; }
        int maxAttempts() { return maxAttempts; }
        Duration initialBackoff() { return initialBackoff; }
        Duration maxBackoff() { return maxBackoff; }
        double jitter() { return jitter; }
        Duration shutdownTimeout() { return shutdownTimeout; }
        boolean captureContent() { return captureContent; }

        @Override
        public String toString() {
            return "ValidatedConfiguration[values=<redacted>]";
        }
    }
}
