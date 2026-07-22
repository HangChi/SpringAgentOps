package io.springagentops.trace;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops.trace.storage")
public class TraceStorageProperties {

    private Path contentRoot = Path.of("data", "trace-content");
    private int outboxMaxAttempts = 10;

    public Path getContentRoot() {
        return contentRoot;
    }

    public void setContentRoot(Path contentRoot) {
        this.contentRoot = contentRoot;
    }

    public int getOutboxMaxAttempts() {
        return outboxMaxAttempts;
    }

    public void setOutboxMaxAttempts(int outboxMaxAttempts) {
        if (outboxMaxAttempts < 1) {
            throw new IllegalArgumentException("outboxMaxAttempts must be positive");
        }
        this.outboxMaxAttempts = outboxMaxAttempts;
    }
}
