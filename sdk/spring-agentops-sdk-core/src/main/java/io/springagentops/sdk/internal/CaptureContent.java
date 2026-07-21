package io.springagentops.sdk.internal;

import java.util.Objects;

import io.springagentops.sdk.RedactionResult;

public record CaptureContent(
        String state,
        String mediaType,
        String value,
        RedactionResult.Reason reason) {

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
            new com.fasterxml.jackson.databind.ObjectMapper();
    private static final int MAX_SERIALIZED_VALUE_BYTES = 65_536;

    public CaptureContent {
        boolean captured = "CAPTURED".equals(state);
        if (!captured && !"NOT_CAPTURED".equals(state)) {
            throw new IllegalArgumentException("Unsupported content state");
        }
        if (captured) {
            if (mediaType == null || mediaType.isBlank() || value == null || reason != null) {
                throw new IllegalArgumentException("Captured content requires mediaType and value");
            }
        }
        else if (mediaType != null || value != null || reason == null) {
            throw new IllegalArgumentException("Not-captured content requires only a reason");
        }
    }

    public static CaptureContent captured(String mediaType, String value) {
        return new CaptureContent("CAPTURED", mediaType, value, null);
    }

    public static CaptureContent notCaptured(RedactionResult.Reason reason) {
        return new CaptureContent(
                "NOT_CAPTURED", null, null, Objects.requireNonNull(reason, "reason"));
    }

    public static boolean isWithinValueLimit(String value) {
        try {
            return JSON.writeValueAsBytes(value).length <= MAX_SERIALIZED_VALUE_BYTES;
        }
        catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            return false;
        }
    }
}
