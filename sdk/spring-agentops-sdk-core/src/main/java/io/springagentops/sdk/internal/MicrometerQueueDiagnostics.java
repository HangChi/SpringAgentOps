package io.springagentops.sdk.internal;

import java.util.EnumMap;
import java.util.Map;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

final class MicrometerQueueDiagnostics implements QueueDiagnostics {

    private final Map<QueueDropReason, Counter> droppedCounters;

    MicrometerQueueDiagnostics(
            MeterRegistry registry,
            BoundedTelemetryQueue queue,
            QueueFullPolicy policy) {
        Gauge.builder("springagentops.queue.size", queue, BoundedTelemetryQueue::size)
                .register(registry);

        droppedCounters = new EnumMap<>(QueueDropReason.class);
        for (QueueDropReason reason : QueueDropReason.values()) {
            Counter counter = Counter.builder("springagentops.queue.dropped")
                    .tags("policy", policy.name(), "reason", reason.name())
                    .register(registry);
            droppedCounters.put(reason, counter);
        }
    }

    @Override
    public void dropped(QueueDropReason reason, int count) {
        if (count > 0) {
            droppedCounters.get(reason).increment(count);
        }
    }
}
