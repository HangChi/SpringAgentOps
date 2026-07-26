package io.springagentops.security;

import java.util.Objects;

public record Pepper(String reference, char[] value) {

    public Pepper {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(value, "value");
        if (reference.isBlank() || value.length < 12) {
            throw new IllegalArgumentException("pepper reference and value must be configured");
        }
        value = value.clone();
    }

    @Override
    public char[] value() {
        return value.clone();
    }
}
