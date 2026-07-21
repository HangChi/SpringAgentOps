package io.springagentops.sdk.internal;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

import io.micrometer.core.instrument.MeterRegistry;

public final class BoundedTelemetryQueue implements CompletedSpanSink, AutoCloseable {

    private static final int MAX_CAPACITY = 1_000_000;

    private final int capacity;
    private final QueueFullPolicy policy;
    private final Deque<CompletedSpanRecord> records;
    private final ReentrantLock lock = new ReentrantLock();
    private final QueueDiagnostics diagnostics;

    private QueueState state = QueueState.OPEN;

    public BoundedTelemetryQueue(int capacity, QueueFullPolicy policy) {
        this(capacity, policy, null);
    }

    public BoundedTelemetryQueue(
            int capacity,
            QueueFullPolicy policy,
            MeterRegistry registry) {
        if (capacity < 1 || capacity > MAX_CAPACITY) {
            throw new QueueConfigurationException();
        }
        this.capacity = capacity;
        this.policy = Objects.requireNonNull(policy, "policy");
        this.records = new ArrayDeque<>(capacity);
        this.diagnostics = registry == null
                ? QueueDiagnostics.noOp()
                : new MicrometerQueueDiagnostics(registry, this, policy);
    }

    @Override
    public void accept(CompletedSpanRecord record) {
        offer(record);
    }

    public QueueOfferResult offer(CompletedSpanRecord record) {
        Objects.requireNonNull(record, "record");
        QueueOfferResult result;
        QueueDropReason dropReason = null;

        lock.lock();
        try {
            if (state != QueueState.OPEN) {
                result = QueueOfferResult.CLOSED;
                dropReason = QueueDropReason.CLOSED;
            }
            else if (records.size() < capacity) {
                records.addLast(record);
                result = QueueOfferResult.ENQUEUED;
            }
            else if (policy == QueueFullPolicy.DROP_NEWEST) {
                result = QueueOfferResult.DROPPED_NEWEST;
                dropReason = QueueDropReason.FULL;
            }
            else {
                records.removeFirst();
                records.addLast(record);
                result = QueueOfferResult.DROPPED_OLDEST;
                dropReason = QueueDropReason.FULL;
            }
        }
        finally {
            lock.unlock();
        }

        if (dropReason != null) {
            diagnostics.dropped(dropReason);
        }
        return result;
    }

    public CompletedSpanRecord poll() {
        lock.lock();
        try {
            CompletedSpanRecord record = records.pollFirst();
            if (state == QueueState.DRAINING && records.isEmpty()) {
                state = QueueState.CLOSED;
            }
            return record;
        }
        finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return records.size();
        }
        finally {
            lock.unlock();
        }
    }

    public int capacity() {
        return capacity;
    }

    public QueueState state() {
        lock.lock();
        try {
            return state;
        }
        finally {
            lock.unlock();
        }
    }

    public int discardForShutdown(int additionalCount) {
        if (additionalCount < 0) {
            throw new IllegalArgumentException("additionalCount must not be negative");
        }
        int discarded;
        lock.lock();
        try {
            discarded = records.size() + additionalCount;
            records.clear();
            state = QueueState.CLOSED;
        }
        finally {
            lock.unlock();
        }
        diagnostics.dropped(QueueDropReason.SHUTDOWN_TIMEOUT, discarded);
        return discarded;
    }

    @Override
    public void close() {
        lock.lock();
        try {
            if (state == QueueState.OPEN) {
                state = records.isEmpty() ? QueueState.CLOSED : QueueState.DRAINING;
            }
        }
        finally {
            lock.unlock();
        }
    }
}
