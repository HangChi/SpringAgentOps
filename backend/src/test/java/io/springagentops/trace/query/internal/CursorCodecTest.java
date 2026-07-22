package io.springagentops.trace.query.internal;

import java.time.Instant;

import io.springagentops.trace.query.TraceQueryRepository;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class CursorCodecTest {

    private final CursorCodec codec = new CursorCodec(
            "005-trace-query-test-secret-with-32-bytes".getBytes());
    private final TraceQueryRepository.Filter filter = new TraceQueryRepository.Filter(
            Instant.parse("2026-07-21T00:00:00Z"),
            Instant.parse("2026-07-22T00:00:00Z"),
            "OK", "production", "checkout", "agent-v3", "gpt-4.1", "lookup",
            25L, null);

    @Test
    void roundTripsProjectFilterAndStableSortTuple() {
        TraceQueryRepository.CursorPosition position = new TraceQueryRepository.CursorPosition(
                Instant.parse("2026-07-21T12:00:00Z"),
                "4bf92f3577b34da6a3ce929d0e0e4736");

        String token = codec.encode("project-alpha", filter, position);

        assertThat(codec.decode(token, "project-alpha", filter)).isEqualTo(position);
    }

    @Test
    void rejectsTamperingAndReuseAcrossProjectOrFilters() {
        String token = codec.encode("project-alpha", filter, new TraceQueryRepository.CursorPosition(
                Instant.parse("2026-07-21T12:00:00Z"),
                "4bf92f3577b34da6a3ce929d0e0e4736"));
        String tampered = token.substring(0, token.length() - 1)
                + (token.endsWith("A") ? "B" : "A");

        assertThatThrownBy(() -> codec.decode(tampered, "project-alpha", filter))
                .isInstanceOf(CursorCodec.InvalidCursorException.class);
        assertThatThrownBy(() -> codec.decode(token, "project-beta", filter))
                .isInstanceOf(CursorCodec.InvalidCursorException.class);
        TraceQueryRepository.Filter changed = new TraceQueryRepository.Filter(
                filter.from(), filter.to(), "ERROR", filter.environment(), filter.serviceName(),
                filter.agent(), filter.model(), filter.tool(), filter.minDurationMs(), filter.traceId());
        assertThatThrownBy(() -> codec.decode(token, "project-alpha", changed))
                .isInstanceOf(CursorCodec.InvalidCursorException.class);
    }
}
