package io.springagentops.sdk.internal;

public final class QueueConfigurationException extends IllegalArgumentException {

    public static final String CODE = "ST_CONFIG_RANGE";
    public static final String PROPERTY_NAME = "springagentops.export.queue.capacity";

    public QueueConfigurationException() {
        super(CODE + ": " + PROPERTY_NAME);
    }

    public String code() {
        return CODE;
    }

    public String propertyName() {
        return PROPERTY_NAME;
    }
}
