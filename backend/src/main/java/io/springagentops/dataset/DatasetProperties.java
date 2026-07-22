package io.springagentops.dataset;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("spring-agentops.dataset")
public class DatasetProperties {

    private int maxCases = 10_000;
    private int maxFileBytes = 50 * 1024 * 1024;
    private int maxLineBytes = 1024 * 1024;
    private int maxJsonDepth = 100;
    private int maxTags = 50;
    private int maxMetadataBytes = 64 * 1024;
    private int maxValidationErrors = 100;

    public static DatasetProperties defaults() {
        return new DatasetProperties();
    }

    public int getMaxCases() { return maxCases; }
    public void setMaxCases(int maxCases) { this.maxCases = positive(maxCases, "maxCases"); }
    public int getMaxFileBytes() { return maxFileBytes; }
    public void setMaxFileBytes(int maxFileBytes) {
        this.maxFileBytes = positive(maxFileBytes, "maxFileBytes");
    }
    public int getMaxLineBytes() { return maxLineBytes; }
    public void setMaxLineBytes(int maxLineBytes) {
        this.maxLineBytes = positive(maxLineBytes, "maxLineBytes");
    }
    public int getMaxJsonDepth() { return maxJsonDepth; }
    public void setMaxJsonDepth(int maxJsonDepth) {
        this.maxJsonDepth = positive(maxJsonDepth, "maxJsonDepth");
    }
    public int getMaxTags() { return maxTags; }
    public void setMaxTags(int maxTags) { this.maxTags = positive(maxTags, "maxTags"); }
    public int getMaxMetadataBytes() { return maxMetadataBytes; }
    public void setMaxMetadataBytes(int maxMetadataBytes) {
        this.maxMetadataBytes = positive(maxMetadataBytes, "maxMetadataBytes");
    }
    public int getMaxValidationErrors() { return maxValidationErrors; }
    public void setMaxValidationErrors(int maxValidationErrors) {
        this.maxValidationErrors = positive(maxValidationErrors, "maxValidationErrors");
    }

    private static int positive(int value, String name) {
        if (value < 1) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return value;
    }
}
