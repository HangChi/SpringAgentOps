package io.springagentops.sdk.internal;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.sdk.TelemetryIdGenerator;

public final class TraceBatchAssembler {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final BoundedTelemetryQueue queue;
    private final TraceBatchJsonSerializer serializer;
    private final ResourceIdentity resource;
    private final TelemetryIdGenerator idGenerator;
    private final BatchLimits limits;
    private final Deque<CompletedSpanRecord> deferred = new ArrayDeque<>();

    public TraceBatchAssembler(
            BoundedTelemetryQueue queue,
            TraceBatchJsonSerializer serializer,
            ResourceIdentity resource,
            TelemetryIdGenerator idGenerator,
            BatchLimits limits) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.serializer = Objects.requireNonNull(serializer, "serializer");
        this.resource = Objects.requireNonNull(resource, "resource");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.limits = Objects.requireNonNull(limits, "limits");
    }

    public synchronized Optional<ExportBatch> assembleNext(Instant sentAt) {
        Objects.requireNonNull(sentAt, "sentAt");
        while (true) {
            List<CompletedSpanRecord> records = collectRecords();
            if (records.isEmpty()) {
                return Optional.empty();
            }

            byte[] payload = serializer.serialize(sentAt, resource, records);
            while (payload.length > BatchLimits.CONTRACT_MAX_PAYLOAD_BYTES
                    && records.size() > 1) {
                deferred.addFirst(records.removeLast());
                payload = serializer.serialize(sentAt, resource, records);
            }
            if (payload.length > BatchLimits.CONTRACT_MAX_PAYLOAD_BYTES) {
                continue;
            }

            int contentBytes = records.stream().mapToInt(TraceBatchAssembler::contentBytes).sum();
            int traceCount = (int) records.stream()
                    .map(CompletedSpanRecord::traceId)
                    .distinct()
                    .count();
            return Optional.of(new ExportBatch(
                    idGenerator.newIdempotencyKey(),
                    payload,
                    traceCount,
                    records.size(),
                    contentBytes,
                    sentAt));
        }
    }

    public synchronized int pendingRecordCount() {
        return deferred.size();
    }

    private List<CompletedSpanRecord> collectRecords() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        Set<String> traceIds = new LinkedHashSet<>();
        Map<String, Integer> spansPerTrace = new LinkedHashMap<>();
        int contentBytes = 0;

        while (records.size() < limits.maxSpans()) {
            CompletedSpanRecord candidate = nextRecord();
            if (candidate == null) {
                break;
            }
            int candidateContentBytes = contentBytes(candidate);
            boolean newTrace = !traceIds.contains(candidate.traceId());
            boolean fits = (!newTrace || traceIds.size() < limits.maxTraces())
                    && spansPerTrace.getOrDefault(candidate.traceId(), 0)
                    < BatchLimits.CONTRACT_MAX_SPANS_PER_TRACE
                    && contentBytes + candidateContentBytes <= limits.maxContentBytes();
            if (!fits) {
                if (records.isEmpty()) {
                    continue;
                }
                deferred.addFirst(candidate);
                break;
            }

            records.add(candidate);
            traceIds.add(candidate.traceId());
            spansPerTrace.merge(candidate.traceId(), 1, Integer::sum);
            contentBytes += candidateContentBytes;
        }
        return records;
    }

    private CompletedSpanRecord nextRecord() {
        return deferred.isEmpty() ? queue.poll() : deferred.removeFirst();
    }

    private static int contentBytes(CompletedSpanRecord record) {
        return contentBytes(record.input()) + contentBytes(record.output());
    }

    private static int contentBytes(CaptureContent content) {
        if (!"CAPTURED".equals(content.state())) {
            return 0;
        }
        try {
            return JSON.writeValueAsBytes(content.value()).length;
        }
        catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Cannot measure captured content", exception);
        }
    }
}
