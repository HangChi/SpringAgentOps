package io.springagentops.sdk.contract;

import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.internal.BatchLimits;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.TraceBatchAssembler;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class TraceBatchAssemblerContractTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant SENT_AT = Instant.parse("2026-07-21T00:01:00Z");
    private static final ResourceIdentity RESOURCE = new ResourceIdentity(
            "checkout-agent", "test", Map.of("service.version", "1.0.0"));

    private final TraceContractFixtures fixtures = TraceContractFixtures.load();

    @Test
    void groupsInterleavedSpansByTraceIntoOneSchemaValidBatch() throws Exception {
        BoundedTelemetryQueue queue = queue();
        queue.offer(record('1', 'a', null, notCaptured()));
        queue.offer(record('2', 'b', null, notCaptured()));
        queue.offer(record('1', 'c', "a".repeat(16), notCaptured()));
        TraceBatchAssembler assembler = assembler(queue, new BatchLimits(2, 3));

        var batch = assembler.assembleNext(SENT_AT).orElseThrow();
        JsonNode payload = JSON.readTree(batch.payload());

        assertThat(fixtures.validate(payload)).isEmpty();
        assertThat(payload.at("/resource/serviceName").asText()).isEqualTo("checkout-agent");
        assertThat(payload.path("traces")).hasSize(2);
        assertThat(payload.at("/traces/0/traceId").asText()).isEqualTo("1".repeat(32));
        assertThat(payload.at("/traces/0/spans/0/spanId").asText()).isEqualTo("a".repeat(16));
        assertThat(payload.at("/traces/0/spans/1/spanId").asText()).isEqualTo("c".repeat(16));
        assertThat(payload.at("/traces/1/traceId").asText()).isEqualTo("2".repeat(32));
        assertThat(batch.traceCount()).isEqualTo(2);
        assertThat(batch.spanCount()).isEqualTo(3);
        assertThat(batch.idempotencyKey()).isEqualTo("batch-key-0000001");
        assertThat(assembler.assembleNext(SENT_AT)).isEmpty();
    }

    @Test
    void preservesTheFirstOverflowRecordForTheNextBatch() throws Exception {
        BoundedTelemetryQueue queue = queue();
        queue.offer(record('1', 'a', null, notCaptured()));
        queue.offer(record('2', 'b', null, notCaptured()));
        TraceBatchAssembler assembler = assembler(queue, new BatchLimits(1, 5));

        JsonNode first = JSON.readTree(assembler.assembleNext(SENT_AT).orElseThrow().payload());
        JsonNode second = JSON.readTree(assembler.assembleNext(SENT_AT).orElseThrow().payload());

        assertThat(first.path("traces")).hasSize(1);
        assertThat(first.at("/traces/0/traceId").asText()).isEqualTo("1".repeat(32));
        assertThat(second.path("traces")).hasSize(1);
        assertThat(second.at("/traces/0/traceId").asText()).isEqualTo("2".repeat(32));
        assertThat(assembler.assembleNext(SENT_AT)).isEmpty();
    }

    @Test
    void sealsBeforeTheBatchContentLimitWithoutLosingTheOverflowRecord() {
        BoundedTelemetryQueue queue = queue();
        CaptureContent captured = CaptureContent.captured("text/plain", "abc");
        queue.offer(record('1', 'a', null, captured));
        queue.offer(record('1', 'b', "a".repeat(16), captured));
        queue.offer(record('1', 'c', "a".repeat(16), captured));
        TraceBatchAssembler assembler = assembler(queue, new BatchLimits(5, 5, 10));

        var first = assembler.assembleNext(SENT_AT).orElseThrow();
        var second = assembler.assembleNext(SENT_AT).orElseThrow();

        assertThat(first.spanCount()).isEqualTo(2);
        assertThat(first.contentBytes()).isEqualTo(10);
        assertThat(second.spanCount()).isEqualTo(1);
        assertThat(second.contentBytes()).isEqualTo(5);
        assertThat(assembler.assembleNext(SENT_AT)).isEmpty();
    }

    @Test
    void childOnlyBatchIsInProgressUntilTheLateRootArrives() throws Exception {
        BoundedTelemetryQueue queue = queue();
        TraceBatchAssembler assembler = assembler(queue, new BatchLimits(1, 5));
        queue.offer(record('1', 'b', "a".repeat(16), notCaptured()));

        JsonNode childOnly = JSON.readTree(
                assembler.assembleNext(SENT_AT).orElseThrow().payload());

        assertThat(childOnly.at("/traces/0/completion").asText()).isEqualTo("IN_PROGRESS");
        assertThat(childOnly.at("/traces/0/rootSpanId").isMissingNode()).isTrue();

        queue.offer(record('1', 'a', null, notCaptured()));
        JsonNode lateRoot = JSON.readTree(
                assembler.assembleNext(SENT_AT.plusSeconds(1)).orElseThrow().payload());

        assertThat(lateRoot.at("/traces/0/completion").asText()).isEqualTo("COMPLETE");
        assertThat(lateRoot.at("/traces/0/rootSpanId").asText()).isEqualTo("a".repeat(16));
    }

    private static TraceBatchAssembler assembler(
            BoundedTelemetryQueue queue,
            BatchLimits limits) {
        return new TraceBatchAssembler(
                queue,
                new TraceBatchJsonSerializer("spring-agentops-java", "0.0.1"),
                RESOURCE,
                new FixedIds(),
                limits);
    }

    private static BoundedTelemetryQueue queue() {
        return new BoundedTelemetryQueue(10, QueueFullPolicy.DROP_OLDEST);
    }

    private static CompletedSpanRecord record(
            char trace,
            char span,
            String parentSpanId,
            CaptureContent input) {
        return new CompletedSpanRecord(
                String.valueOf(trace).repeat(32),
                String.valueOf(span).repeat(16),
                parentSpanId,
                "01",
                "MODEL",
                "CLIENT",
                "chat gpt-test",
                Instant.parse("2026-07-21T00:00:00Z"),
                Instant.parse("2026-07-21T00:00:01Z"),
                "OK",
                null,
                Map.of(
                        "gen_ai.operation.name", "chat",
                        "gen_ai.provider.name", "openai",
                        "gen_ai.request.model", "gpt-test"),
                input,
                notCaptured());
    }

    private static CaptureContent notCaptured() {
        return CaptureContent.notCaptured(RedactionResult.Reason.DISABLED);
    }

    private static final class FixedIds implements TelemetryIdGenerator {

        @Override
        public String newTraceId() {
            return "f".repeat(32);
        }

        @Override
        public String newSpanId() {
            return "e".repeat(16);
        }

        @Override
        public String newIdempotencyKey() {
            return "batch-key-0000001";
        }
    }
}
