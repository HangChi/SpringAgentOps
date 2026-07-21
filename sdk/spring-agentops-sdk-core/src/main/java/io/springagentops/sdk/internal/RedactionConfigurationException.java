package io.springagentops.sdk.internal;

import java.util.Objects;

public final class RedactionConfigurationException extends IllegalArgumentException {

    private static final String CODE = "ST_CONFIG_REDACTION_RULE";

    private final String propertyName;

    public RedactionConfigurationException(String propertyName) {
        super(CODE + ": " + Objects.requireNonNull(propertyName, "propertyName"));
        this.propertyName = propertyName;
    }

    public String code() {
        return CODE;
    }

    public String propertyName() {
        return propertyName;
    }
}
