package io.springagentops.starter.autoconfigure;

import java.time.Duration;
import java.util.List;

import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.RedactionRules;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops")
class SpringAgentOpsProperties {

    /** Whether SpringAgentOps telemetry collection and export are enabled. */
    private boolean enabled;

    /** Trace ingestion endpoint used when the Starter is enabled. */
    private String endpoint;

    /** Project API Key sent only by the export transport. */
    private String apiKey;

    /** Deployment environment written to the exported resource. */
    private String environment;

    /** Service name written to the exported resource. */
    private String serviceName;

    /** Maximum time spent draining telemetry during application shutdown. */
    private Duration shutdownTimeout = Duration.ofSeconds(2);

    private final Export export = new Export();
    private final Capture capture = new Capture();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getEnvironment() {
        return environment;
    }

    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    public String getServiceName() {
        return serviceName;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }

    public Duration getShutdownTimeout() {
        return shutdownTimeout;
    }

    public void setShutdownTimeout(Duration shutdownTimeout) {
        this.shutdownTimeout = shutdownTimeout;
    }

    public Export getExport() {
        return export;
    }

    public Capture getCapture() {
        return capture;
    }

    static final class Export {

        /** Interval between regular export cycles. */
        private Duration interval = Duration.ofSeconds(5);

        /** Whether request bodies are compressed with GZIP. */
        private boolean gzip = true;

        private final Batch batch = new Batch();
        private final Queue queue = new Queue();
        private final Retry retry = new Retry();

        public Duration getInterval() {
            return interval;
        }

        public void setInterval(Duration interval) {
            this.interval = interval;
        }

        public boolean isGzip() {
            return gzip;
        }

        public void setGzip(boolean gzip) {
            this.gzip = gzip;
        }

        public Batch getBatch() {
            return batch;
        }

        public Queue getQueue() {
            return queue;
        }

        public Retry getRetry() {
            return retry;
        }
    }

    static final class Batch {

        /** Maximum traces assembled into one request. */
        private int maxTraces = 50;

        /** Maximum spans assembled into one request. */
        private int maxSpans = 512;

        public int getMaxTraces() {
            return maxTraces;
        }

        public void setMaxTraces(int maxTraces) {
            this.maxTraces = maxTraces;
        }

        public int getMaxSpans() {
            return maxSpans;
        }

        public void setMaxSpans(int maxSpans) {
            this.maxSpans = maxSpans;
        }
    }

    static final class Queue {

        /** Maximum completed spans held in memory; fixed after startup. */
        private int capacity = 8192;

        /** Which completed span is discarded when the queue is full. */
        private QueueFullPolicy fullPolicy = QueueFullPolicy.DROP_OLDEST;

        public int getCapacity() {
            return capacity;
        }

        public void setCapacity(int capacity) {
            this.capacity = capacity;
        }

        public QueueFullPolicy getFullPolicy() {
            return fullPolicy;
        }

        public void setFullPolicy(QueueFullPolicy fullPolicy) {
            this.fullPolicy = fullPolicy;
        }
    }

    static final class Retry {

        /** Maximum transport attempts including the initial request. */
        private int maxAttempts = 3;

        /** Backoff after the first retryable failure. */
        private Duration initialBackoff = Duration.ofMillis(500);

        /** Maximum retry backoff. */
        private Duration maxBackoff = Duration.ofSeconds(5);

        /** Random proportional jitter in the inclusive range zero to one. */
        private double jitter = 0.2;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public Duration getInitialBackoff() {
            return initialBackoff;
        }

        public void setInitialBackoff(Duration initialBackoff) {
            this.initialBackoff = initialBackoff;
        }

        public Duration getMaxBackoff() {
            return maxBackoff;
        }

        public void setMaxBackoff(Duration maxBackoff) {
            this.maxBackoff = maxBackoff;
        }

        public double getJitter() {
            return jitter;
        }

        public void setJitter(double jitter) {
            this.jitter = jitter;
        }
    }

    static final class Capture {

        /** Whether model and tool content is read and captured after client redaction. */
        private boolean content;

        private final Redaction redaction = new Redaction();

        public boolean isContent() {
            return content;
        }

        public void setContent(boolean content) {
            this.content = content;
        }

        public Redaction getRedaction() {
            return redaction;
        }
    }

    static final class Redaction {

        /** Case-insensitive JSON field names whose values are replaced. */
        private List<String> fixedFieldNames =
                List.of("password", "token", "authorization", "cookie");

        /** Bounded JSON Path expressions compiled when the application starts. */
        private List<String> jsonPath = List.of();

        /** Case-insensitive HTTP header names whose values are replaced. */
        private List<String> headerNames = List.of("authorization", "cookie");

        /** Case-insensitive URI query parameter names whose values are replaced. */
        private List<String> queryParameterNames = List.of("api_key", "access_token");

        /** Bounded regular expressions compiled when the application starts. */
        private List<String> regex = List.of();

        public List<String> getFixedFieldNames() {
            return fixedFieldNames;
        }

        public void setFixedFieldNames(List<String> fixedFieldNames) {
            this.fixedFieldNames = List.copyOf(fixedFieldNames);
        }

        public List<String> getJsonPath() {
            return jsonPath;
        }

        public void setJsonPath(List<String> jsonPath) {
            this.jsonPath = List.copyOf(jsonPath);
        }

        public List<String> getHeaderNames() {
            return headerNames;
        }

        public void setHeaderNames(List<String> headerNames) {
            this.headerNames = List.copyOf(headerNames);
        }

        public List<String> getQueryParameterNames() {
            return queryParameterNames;
        }

        public void setQueryParameterNames(List<String> queryParameterNames) {
            this.queryParameterNames = List.copyOf(queryParameterNames);
        }

        public List<String> getRegex() {
            return regex;
        }

        public void setRegex(List<String> regex) {
            this.regex = List.copyOf(regex);
        }

        RedactionRules toRules() {
            return new RedactionRules(
                    fixedFieldNames,
                    jsonPath,
                    headerNames,
                    queryParameterNames,
                    regex);
        }
    }
}
