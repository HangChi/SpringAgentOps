package io.springagentops.springai.observation;

import java.util.Objects;
import java.util.function.Supplier;

import io.springagentops.sdk.ContentCandidate;
import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.internal.CaptureContent;

public final class ObservationContentMapper {

    private final ContentRedactor redactor;

    private ObservationContentMapper(ContentRedactor redactor) {
        this.redactor = redactor;
    }

    public static ObservationContentMapper disabled() {
        return new ObservationContentMapper(null);
    }

    public static ObservationContentMapper enabled(ContentRedactor redactor) {
        return new ObservationContentMapper(Objects.requireNonNull(redactor, "redactor"));
    }

    public CaptureContent map(Supplier<ContentCandidate> candidateSupplier) {
        if (redactor == null) {
            return CaptureContent.notCaptured(RedactionResult.Reason.DISABLED);
        }
        try {
            ContentCandidate candidate = candidateSupplier.get();
            if (candidate == null) {
                return CaptureContent.notCaptured(RedactionResult.Reason.SOURCE_UNAVAILABLE);
            }
            RedactionResult result = Objects.requireNonNull(redactor.redact(candidate));
            if (result instanceof RedactionResult.Captured captured) {
                if (!CaptureContent.isWithinValueLimit(captured.value())) {
                    return CaptureContent.notCaptured(RedactionResult.Reason.LIMIT_EXCEEDED);
                }
                return CaptureContent.captured(captured.mediaType(), captured.value());
            }
            return CaptureContent.notCaptured(((RedactionResult.NotCaptured) result).reason());
        }
        catch (Throwable failure) {
            TelemetryFailureBoundary.rethrowIfFatal(failure);
            return CaptureContent.notCaptured(RedactionResult.Reason.REDACTION_FAILED);
        }
    }
}
