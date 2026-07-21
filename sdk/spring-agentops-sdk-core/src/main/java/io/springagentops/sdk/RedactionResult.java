package io.springagentops.sdk;

import java.util.Objects;

public sealed interface RedactionResult
        permits RedactionResult.Captured, RedactionResult.NotCaptured {

    record Captured(String mediaType, String value) implements RedactionResult {

        public Captured {
            if (mediaType == null || mediaType.isBlank()) {
                throw new IllegalArgumentException("mediaType is required");
            }
            Objects.requireNonNull(value, "value");
        }
    }

    record NotCaptured(Reason reason) implements RedactionResult {

        public NotCaptured {
            Objects.requireNonNull(reason, "reason");
        }
    }

    enum Reason {
        DISABLED,
        SOURCE_UNAVAILABLE,
        REDACTION_FAILED,
        LIMIT_EXCEEDED,
        UNSUPPORTED_TYPE
    }
}
