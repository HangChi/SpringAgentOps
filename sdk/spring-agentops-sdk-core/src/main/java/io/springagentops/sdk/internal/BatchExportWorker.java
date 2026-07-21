package io.springagentops.sdk.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;

import io.springagentops.sdk.ExportRequest;
import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.TransportException;
import io.springagentops.sdk.TransportResult;

public final class BatchExportWorker {

    private static final int CONTRACT_MAX_COMPRESSED_BYTES = 2 * 1_048_576;

    private final TraceBatchAssembler assembler;
    private final TraceTransport transport;
    private final RetryPolicy retryPolicy;
    private final boolean gzip;
    private final RetrySleeper sleeper;
    private final AtomicInteger inFlightSpanCount = new AtomicInteger();

    public BatchExportWorker(
            TraceBatchAssembler assembler,
            TraceTransport transport,
            RetryPolicy retryPolicy,
            boolean gzip,
            RetrySleeper sleeper) {
        this.assembler = Objects.requireNonNull(assembler, "assembler");
        this.transport = Objects.requireNonNull(transport, "transport");
        this.retryPolicy = Objects.requireNonNull(retryPolicy, "retryPolicy");
        this.gzip = gzip;
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
    }

    public Optional<BatchExportResult> exportNextBatch(Instant sentAt) {
        Optional<ExportBatch> assembled = assembler.assembleNext(sentAt);
        if (assembled.isEmpty()) {
            return Optional.empty();
        }
        ExportBatch batch = assembled.orElseThrow();
        inFlightSpanCount.set(batch.spanCount());
        try {
            ExportRequest request = request(batch);
            if (request.body().length > CONTRACT_MAX_COMPRESSED_BYTES) {
                return Optional.of(new BatchExportResult(ExportOutcome.TERMINAL, 0, 413));
            }

            for (int attempt = 1; attempt <= retryPolicy.maxAttempts(); attempt++) {
                try {
                    TransportResult result = transport.send(request);
                    if (result.statusCode() == 202) {
                        return Optional.of(new BatchExportResult(
                                ExportOutcome.ACCEPTED, attempt, result.statusCode()));
                    }
                    if (result.statusCode() == 207) {
                        return Optional.of(new BatchExportResult(
                                ExportOutcome.PARTIAL, attempt, result.statusCode()));
                    }
                    if (!isRetryable(result.statusCode())) {
                        return Optional.of(new BatchExportResult(
                                ExportOutcome.TERMINAL, attempt, result.statusCode()));
                    }
                    if (attempt == retryPolicy.maxAttempts()) {
                        return Optional.of(new BatchExportResult(
                                ExportOutcome.TERMINAL, attempt, result.statusCode()));
                    }
                    sleep(attempt, result.retryAfter());
                }
                catch (TransportException exception) {
                    if (attempt == retryPolicy.maxAttempts()) {
                        return Optional.of(new BatchExportResult(
                                ExportOutcome.TERMINAL, attempt, 0));
                    }
                    sleep(attempt, null);
                }
            }
            throw new IllegalStateException("unreachable retry state");
        }
        finally {
            inFlightSpanCount.set(0);
        }
    }

    public int unexportedSpanCount() {
        return inFlightSpanCount.get() + assembler.pendingRecordCount();
    }

    private void sleep(int failedAttempt, Duration retryAfter) {
        sleeper.sleep(retryPolicy.delayAfter(failedAttempt, retryAfter));
    }

    private ExportRequest request(ExportBatch batch) {
        byte[] payload = batch.payload();
        if (!gzip) {
            return new ExportRequest(batch.idempotencyKey(), payload, payload, null);
        }
        return new ExportRequest(
                batch.idempotencyKey(), payload, gzip(payload), "gzip");
    }

    private static byte[] gzip(byte[] payload) {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
                gzip.write(payload);
            }
            return output.toByteArray();
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot gzip export batch", exception);
        }
    }

    private static boolean isRetryable(int statusCode) {
        return statusCode == 429 || statusCode == 503;
    }
}
