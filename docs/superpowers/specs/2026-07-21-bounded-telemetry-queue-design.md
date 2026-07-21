# Bounded Telemetry Queue Design

**Date:** 2026-07-21
**Feature:** `002-spring-boot-starter`
**Tasks:** T050-T052
**Status:** Approved, pending written-spec review

## Goal

Add a fixed-capacity in-memory queue for immutable, already-redacted
`CompletedSpanRecord` values. Queue saturation and shutdown must never change
host application behavior, and every rejected or displaced record must be
observable through low-cardinality metrics.

## Scope

This slice owns:

- capacity validation and immutable queue configuration;
- `DROP_OLDEST` and `DROP_NEWEST` full-queue policies;
- `OPEN`, `DRAINING`, and `CLOSED` lifecycle behavior;
- non-waiting producer operations and single-consumer polling;
- queue size and dropped-record Micrometer metrics;
- Spring Boot configuration binding and metadata for queue capacity and policy;
- deterministic behavior, concurrency, race, and metric-cardinality tests.

Batch assembly, worker scheduling, HTTP export, retry, and shutdown timeout are
reserved for T060-T063 and T080-T082. This slice exposes the queue operations
those later tasks require but does not create a worker or network client.

## Architecture

The core module owns an internal `BoundedTelemetryQueue` that implements
`CompletedSpanSink`. Spring AI observation handlers therefore continue to emit
only normalized, immutable, already-redacted records through their existing
sink boundary.

The queue uses an `ArrayDeque` protected by one short, non-fair
`ReentrantLock`. Every critical section performs only bounded in-memory state
changes. It does not use a condition, sleep, future, blocking queue operation,
network call, compression, serialization, or disk access. This provides atomic
full-policy and lifecycle semantics without adding a queue library.

Micrometer integration is isolated behind an internal queue diagnostics
component. The queue reports only fixed enum values to that component; it never
passes a record, identifier, content value, endpoint, service name, exception
message, or arbitrary configuration string into metric tags.

## Interfaces and State

The queue provides the following internal operations:

```java
final class BoundedTelemetryQueue implements CompletedSpanSink, AutoCloseable {
    OfferResult offer(CompletedSpanRecord record);
    CompletedSpanRecord poll();
    int size();
    int capacity();
    State state();
    void close();
}
```

`CompletedSpanSink.accept(record)` delegates to `offer(record)` and deliberately
ignores its result. Queue loss is reported through metrics rather than changing
the observation callback's control flow.

Allowed values are fixed:

```text
FullPolicy:  DROP_OLDEST | DROP_NEWEST
OfferResult: ENQUEUED | DROPPED_OLDEST | DROPPED_NEWEST | CLOSED
State:       OPEN | DRAINING | CLOSED
DropReason:  FULL | CLOSED
```

Capacity is fixed at construction and must be in the configuration-contract
range `1..1,000,000`. The default is `8192`; the default policy is
`DROP_OLDEST`.

## Offer and Drain Semantics

While `OPEN`:

- an offer below capacity appends the current record and returns `ENQUEUED`;
- at capacity with `DROP_NEWEST`, the queue remains unchanged, the current
  record is counted as dropped, and the result is `DROPPED_NEWEST`;
- at capacity with `DROP_OLDEST`, the head is removed and counted as dropped,
  the current record is appended in the same critical section, and the result
  is `DROPPED_OLDEST`.

`close()` is idempotent. Closing an empty queue moves directly to `CLOSED`.
Closing a non-empty queue moves to `DRAINING`: offers are rejected, but the
single consumer may continue polling existing records. Polling the last record
from a draining queue atomically moves it to `CLOSED`. Polling an empty queue
returns `null` and never reopens it.

An offer in either `DRAINING` or `CLOSED` returns `CLOSED`, increments the drop
counter with the configured policy and `reason=CLOSED`, and leaves the queue
unchanged.

At all observable points, `0 <= size <= capacity`. A record displaced by
`DROP_OLDEST` is no longer owned by the queue. A rejected newest or closed-state
record never becomes queue-owned.

## Metrics

The queue registers or updates exactly these meters:

- `springagentops.queue.size`, a gauge with no tags;
- `springagentops.queue.dropped`, a counter with tags `policy` and `reason`.

Allowed tag values are:

| Tag | Values |
|---|---|
| `policy` | `DROP_OLDEST`, `DROP_NEWEST` |
| `reason` | `FULL`, `CLOSED` |

Full-queue displacement or rejection increments one `FULL` counter. Every
offer rejected after close increments one `CLOSED` counter. Normal enqueue,
poll, and close operations do not increment a dropped counter.

When a Micrometer registry is unavailable, the same queue behavior remains
available through no-op diagnostics. The starter uses an available application
registry and does not create a private registry that would be invisible to the
host application's monitoring system.

## Spring Boot Configuration

`SpringAgentOpsProperties` gains the following nested configuration:

```text
springagentops.export.queue.capacity=8192
springagentops.export.queue.full-policy=DROP_OLDEST
```

Capacity values outside `1..1,000,000` fail startup with safe code
`ST_CONFIG_RANGE` and property name
`springagentops.export.queue.capacity`. The error contains no record data or
secret configuration value.

When `springagentops.enabled=false`, auto-configuration still creates no queue,
worker, or meter. When enabled, the queue is constructed once from the bound
capacity and policy. Later slices will connect it to worker and handler beans.

## Failure Isolation

The queue rejects null records at its direct internal API boundary. Observation
callbacks remain protected by their existing telemetry failure boundary, so a
queue implementation failure cannot replace a host business result or
exception.

Metric recording must not occur while queue consistency depends on an external
callback. The diagnostics implementation uses only Micrometer counter
increments and gauge reads and never invokes user code with a record.

## Testing

T050 first adds failing public-behavior tests with capacity two:

- `DROP_OLDEST` retains the second and third records and increments the expected
  counter once;
- `DROP_NEWEST` retains the first and second records and increments the expected
  counter once;
- close rejects new records, counts `reason=CLOSED`, drains existing records in
  order, and becomes fully closed.

T051 adds only the implementation required to make those tests pass, including
the queue properties and configuration metadata.

T052 adds repeatable concurrency and property-style coverage:

- multiple producers plus one consumer never observe a size outside bounds;
- offer-versus-close races never admit a record after the close transition;
- every accepted record is returned at most once;
- repeated close remains idempotent;
- meter names, tag keys, and tag values are exact fixed allowlists;
- trace IDs, span IDs, content canaries, service names, endpoints, and exception
  messages never appear in meter identifiers or tags.

Tests use real queue and `SimpleMeterRegistry` instances rather than mocking
internal collaborators. The full Maven reactor, contract validator, diff check,
and framework-boundary test remain final verification gates.
