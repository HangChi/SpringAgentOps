package io.springagentops.sdk.contract;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.QueueOfferResult;
import io.springagentops.sdk.internal.QueueState;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

final class BoundedQueueConcurrencyTest {

    @Test
    void deterministicOperationsMatchABoundedDequeModel() {
        for (int capacity : new int[] {1, 2, 3, 8}) {
            for (QueueFullPolicy policy : QueueFullPolicy.values()) {
                BoundedTelemetryQueue queue = new BoundedTelemetryQueue(capacity, policy);
                Deque<CompletedSpanRecord> model = new ArrayDeque<>();

                for (int operation = 0; operation < 100; operation++) {
                    if (operation % 4 == 3 && !model.isEmpty()) {
                        assertThat(queue.poll().name())
                                .isEqualTo(model.removeFirst().name());
                    }
                    else {
                        CompletedSpanRecord record = BoundedQueueDropPolicyTest.record(
                                policy + "-" + capacity + "-" + operation);
                        QueueOfferResult actual = queue.offer(record);
                        QueueOfferResult expected = offer(model, record, capacity, policy);
                        assertThat(actual).isEqualTo(expected);
                    }
                    assertThat(queue.size()).isBetween(0, capacity);
                    assertThat(queue.size()).isEqualTo(model.size());
                }

                while (!model.isEmpty()) {
                    assertThat(queue.poll().name())
                            .isEqualTo(model.removeFirst().name());
                }
                assertThat(queue.size()).isZero();
            }
        }
    }

    @Test
    void multipleProducersAndOneConsumerNeverDuplicateOrExceedCapacity() {
        assertTimeout(Duration.ofSeconds(10), () -> {
            int capacity = 32;
            BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                    capacity, QueueFullPolicy.DROP_OLDEST);
            ExecutorService executor = Executors.newFixedThreadPool(5);
            CountDownLatch start = new CountDownLatch(1);
            AtomicBoolean producersDone = new AtomicBoolean();
            Set<String> drained = ConcurrentHashMap.newKeySet();

            try {
                Future<?> consumer = executor.submit(() -> {
                    await(start);
                    while (!producersDone.get() || queue.size() > 0) {
                        CompletedSpanRecord record = queue.poll();
                        if (record == null) {
                            Thread.onSpinWait();
                        }
                        else if (!drained.add(record.name())) {
                            throw new AssertionError("record drained twice: " + record.name());
                        }
                        assertThat(queue.size()).isBetween(0, capacity);
                    }
                });

                Future<?>[] producers = new Future<?>[4];
                for (int producer = 0; producer < producers.length; producer++) {
                    int producerId = producer;
                    producers[producer] = executor.submit(() -> {
                        await(start);
                        for (int item = 0; item < 1_000; item++) {
                            queue.offer(BoundedQueueDropPolicyTest.record(
                                    producerId + "-" + item));
                            assertThat(queue.size()).isBetween(0, capacity);
                        }
                    });
                }

                start.countDown();
                for (Future<?> producer : producers) {
                    producer.get(5, TimeUnit.SECONDS);
                }
                producersDone.set(true);
                consumer.get(5, TimeUnit.SECONDS);
                queue.close();

                assertThat(queue.size()).isZero();
                assertThat(queue.state()).isEqualTo(QueueState.CLOSED);
            }
            finally {
                executor.shutdownNow();
            }
        });
    }

    @Test
    void closeRacingWithOffersNeverAcceptsAnOfferStartedAfterCloseReturns() {
        assertTimeout(Duration.ofSeconds(10), () -> {
            BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
                    32, QueueFullPolicy.DROP_NEWEST);
            ExecutorService executor = Executors.newFixedThreadPool(5);
            CountDownLatch start = new CountDownLatch(1);
            AtomicBoolean closeReturned = new AtomicBoolean();

            try {
                Future<?> closer = executor.submit(() -> {
                    await(start);
                    queue.close();
                    closeReturned.set(true);
                });
                Future<?>[] producers = new Future<?>[4];
                for (int producer = 0; producer < producers.length; producer++) {
                    int producerId = producer;
                    producers[producer] = executor.submit(() -> {
                        await(start);
                        for (int item = 0; item < 500; item++) {
                            boolean beganAfterClose = closeReturned.get();
                            QueueOfferResult result = queue.offer(
                                    BoundedQueueDropPolicyTest.record(producerId + "-" + item));
                            if (beganAfterClose) {
                                assertThat(result).isEqualTo(QueueOfferResult.CLOSED);
                            }
                        }
                    });
                }

                start.countDown();
                closer.get(5, TimeUnit.SECONDS);
                for (Future<?> producer : producers) {
                    producer.get(5, TimeUnit.SECONDS);
                }
                assertThat(queue.offer(BoundedQueueDropPolicyTest.record("after-close")))
                        .isEqualTo(QueueOfferResult.CLOSED);

                while (queue.poll() != null) {
                    assertThat(queue.size()).isBetween(0, queue.capacity());
                }
                assertThat(queue.state()).isEqualTo(QueueState.CLOSED);
                assertThat(queue.size()).isZero();
            }
            finally {
                executor.shutdownNow();
            }
        });
    }

    private static QueueOfferResult offer(
            Deque<CompletedSpanRecord> model,
            CompletedSpanRecord record,
            int capacity,
            QueueFullPolicy policy) {
        if (model.size() < capacity) {
            model.addLast(record);
            return QueueOfferResult.ENQUEUED;
        }
        if (policy == QueueFullPolicy.DROP_NEWEST) {
            return QueueOfferResult.DROPPED_NEWEST;
        }
        model.removeFirst();
        model.addLast(record);
        return QueueOfferResult.DROPPED_OLDEST;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted", exception);
        }
    }
}
