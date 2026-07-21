package io.springagentops.sdk;

import java.util.Objects;

public record ContentCandidate(
        Source source,
        Format format,
        String mediaType,
        String value) {

    public ContentCandidate {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(format, "format");
        if (mediaType == null || mediaType.isBlank()) {
            throw new IllegalArgumentException("mediaType is required");
        }
        Objects.requireNonNull(value, "value");
    }

    public enum Source {
        MODEL_INPUT,
        MODEL_OUTPUT,
        TOOL_ARGUMENTS,
        TOOL_RESULT
    }

    public enum Format {
        TEXT,
        JSON,
        HTTP_HEADERS,
        URI
    }
}
