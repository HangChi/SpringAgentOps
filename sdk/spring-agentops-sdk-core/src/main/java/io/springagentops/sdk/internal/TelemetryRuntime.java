package io.springagentops.sdk.internal;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TelemetryRuntime implements AutoCloseable {

    private final BoundedTelemetryQueue queue;
    private final BatchExportWorker worker;
    private final Duration interval;
    private final Duration shutdownTimeout;
    private final Clock clock;
    private final Object monitor = new Object();
    private final AtomicBoolean closeInitiated = new AtomicBoolean();

    private boolean started;
    private boolean draining;
    private volatile boolean stopRequested;
    private boolean stopped;
    private Thread workerThread;

    public TelemetryRuntime(
            BoundedTelemetryQueue queue,
            BatchExportWorker worker,
            Duration interval,
            Duration shutdownTimeout,
            Clock clock) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.worker = Objects.requireNonNull(worker, "worker");
        this.interval = requireNonNegative(interval, "interval");
        this.shutdownTimeout = requireNonNegative(shutdownTimeout, "shutdownTimeout");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void start() {
        synchronized (monitor) {
            if (started || closeInitiated.get()) {
                return;
            }
            started = true;
            workerThread = Thread.ofPlatform()
                    .daemon(true)
                    .name("springagentops-export")
                    .unstarted(this::run);
            workerThread.start();
        }
    }

    @Override
    public void close() {
        if (!closeInitiated.compareAndSet(false, true)) {
            return;
        }

        queue.close();
        Thread thread;
        synchronized (monitor) {
            draining = true;
            monitor.notifyAll();
            thread = workerThread;
            if (!started) {
                queue.discardForShutdown(worker.unexportedSpanCount());
                stopped = true;
                return;
            }
        }

        boolean interrupted = awaitStop();
        synchronized (monitor) {
            if (!stopped) {
                stopRequested = true;
                queue.discardForShutdown(worker.unexportedSpanCount());
                thread.interrupt();
                monitor.notifyAll();
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean awaitStop() {
        long timeoutNanos = shutdownTimeout.toNanos();
        long deadline = System.nanoTime() + timeoutNanos;
        boolean interrupted = false;
        synchronized (monitor) {
            while (!stopped && timeoutNanos > 0) {
                try {
                    long millis = timeoutNanos / 1_000_000;
                    int nanos = (int) (timeoutNanos % 1_000_000);
                    monitor.wait(millis, nanos);
                }
                catch (InterruptedException exception) {
                    interrupted = true;
                    break;
                }
                timeoutNanos = deadline - System.nanoTime();
            }
        }
        return interrupted;
    }

    private void run() {
        try {
            while (!stopRequested) {
                try {
                    if (worker.exportNextBatch(clock.instant()).isPresent()) {
                        continue;
                    }
                }
                catch (RuntimeException ignored) {
                    // Telemetry failures must not escape the worker lifecycle.
                }

                synchronized (monitor) {
                    if (draining && queue.size() == 0
                            && worker.unexportedSpanCount() == 0) {
                        stopRequested = true;
                        break;
                    }
                    if (!draining && !stopRequested) {
                        waitForInterval();
                    }
                }
            }
        }
        finally {
            synchronized (monitor) {
                stopped = true;
                monitor.notifyAll();
            }
        }
    }

    private void waitForInterval() {
        try {
            long millis = interval.toMillis();
            int nanos = interval.minusMillis(millis).getNano();
            monitor.wait(millis, nanos);
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            stopRequested = true;
        }
    }

    private static Duration requireNonNegative(Duration value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isNegative()) {
            throw new IllegalArgumentException(name + " must not be negative");
        }
        return value;
    }
}
