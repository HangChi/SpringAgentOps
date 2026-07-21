package io.springagentops.sdk.internal;

public record BatchExportResult(
        ExportOutcome outcome,
        int attempts,
        int statusCode) {
}
