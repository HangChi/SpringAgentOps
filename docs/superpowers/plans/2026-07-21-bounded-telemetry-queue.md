# Bounded Telemetry Queue Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Do not use subagents for this plan.

**Goal:** Complete T050-T052 with a fixed-capacity queue, deterministic full/close policies, low-cardinality Micrometer metrics, and Spring Boot queue configuration.

**Architecture:** Core owns an internal `BoundedTelemetryQueue` backed by an `ArrayDeque` and one short non-fair lock so capacity, displacement, and lifecycle transitions are atomic. A small internal diagnostics boundary registers only the approved gauge and fixed-tag counters; Starter binds immutable-at-runtime capacity/policy settings and creates the queue only when enabled.

**Tech Stack:** Java 21, Maven, Spring Boot 3.5.14, Micrometer Core, JUnit 5, AssertJ.

## Global Constraints

- Do not use subagents.
- Follow RED -> GREEN -> REFACTOR and record each expected failure before production changes.
- Queue capacity is fixed in `1..1,000,000`; default `8192`.
- Full policy is `DROP_OLDEST` or `DROP_NEWEST`; default `DROP_OLDEST`.
- `offer` performs no condition wait, network, compression, serialization, or disk I/O.
- Queue states move only `OPEN -> DRAINING -> CLOSED`; close is idempotent.
- Closed-state offers increment the dropped counter with the configured policy and `reason=CLOSED`.
- Meter tags are limited to `policy={DROP_OLDEST,DROP_NEWEST}` and `reason={FULL,CLOSED}`.
- Never place record identifiers, content, service names, endpoints, exception messages, or secrets in meter identifiers or tags.

---

### Task 1: T050 Queue Policy RED

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/BoundedQueueDropPolicyTest.java`

**Interfaces:**
- Consumes: `CompletedSpanRecord`, `SimpleMeterRegistry`.
- Produces wished APIs: `BoundedTelemetryQueue`, `QueueFullPolicy`, `QueueOfferResult`, and `QueueState` in `io.springagentops.sdk.internal`.

- [x] **Step 1: Write the capacity-two policy tests**

Create real records named `first`, `second`, and `third`, then exercise the wished API:

```java
@Test
void dropOldestDisplacesTheHeadAndCountsOneFullDrop() {
    SimpleMeterRegistry meters = new SimpleMeterRegistry();
    BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
            2, QueueFullPolicy.DROP_OLDEST, meters);
    assertThat(queue.offer(record("first"))).isEqualTo(QueueOfferResult.ENQUEUED);
    assertThat(queue.offer(record("second"))).isEqualTo(QueueOfferResult.ENQUEUED);
    assertThat(queue.offer(record("third"))).isEqualTo(QueueOfferResult.DROPPED_OLDEST);
    assertThat(queue.poll().name()).isEqualTo("second");
    assertThat(queue.poll().name()).isEqualTo("third");
    assertThat(dropCount(meters, "DROP_OLDEST", "FULL")).isEqualTo(1.0);
}

@Test
void dropNewestRejectsTheCurrentRecordAndCountsOneFullDrop() {
    SimpleMeterRegistry meters = new SimpleMeterRegistry();
    BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
            2, QueueFullPolicy.DROP_NEWEST, meters);
    queue.offer(record("first"));
    queue.offer(record("second"));
    assertThat(queue.offer(record("third"))).isEqualTo(QueueOfferResult.DROPPED_NEWEST);
    assertThat(queue.poll().name()).isEqualTo("first");
    assertThat(queue.poll().name()).isEqualTo("second");
    assertThat(dropCount(meters, "DROP_NEWEST", "FULL")).isEqualTo(1.0);
}
```

- [x] **Step 2: Write the close and draining test**

```java
@Test
void closeRejectsOffersAndAllowsExistingRecordsToDrain() {
    SimpleMeterRegistry meters = new SimpleMeterRegistry();
    BoundedTelemetryQueue queue = new BoundedTelemetryQueue(
            2, QueueFullPolicy.DROP_OLDEST, meters);
    queue.offer(record("first"));
    queue.offer(record("second"));
    queue.close();
    queue.close();
    assertThat(queue.state()).isEqualTo(QueueState.DRAINING);
    assertThat(queue.offer(record("third"))).isEqualTo(QueueOfferResult.CLOSED);
    assertThat(queue.poll().name()).isEqualTo("first");
    assertThat(queue.poll().name()).isEqualTo("second");
    assertThat(queue.state()).isEqualTo(QueueState.CLOSED);
    assertThat(queue.poll()).isNull();
    assertThat(dropCount(meters, "DROP_OLDEST", "CLOSED")).isEqualTo(1.0);
}
```

- [x] **Step 3: Verify RED**

Run:

```powershell
.\mvnw.cmd -pl sdk/spring-agentops-sdk-core -am '-Dtest=BoundedQueueDropPolicyTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: test compilation fails because the four wished queue types do not exist. No production file may be added before this failure is observed.

### Task 2: T051 Core Queue and Metrics GREEN

**Files:**
- Modify: `sdk/spring-agentops-sdk-core/pom.xml`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/QueueFullPolicy.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/QueueOfferResult.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/QueueState.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/QueueDropReason.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/QueueConfigurationException.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/QueueDiagnostics.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/MicrometerQueueDiagnostics.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/BoundedTelemetryQueue.java`
- Modify: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/CoreBoundaryIsFrameworkNeutralTest.java`

**Interfaces:**
- `BoundedTelemetryQueue(int capacity, QueueFullPolicy policy)` uses no-op diagnostics.
- `BoundedTelemetryQueue(int capacity, QueueFullPolicy policy, MeterRegistry registry)` registers the approved meters.
- `accept(record)` delegates to `offer(record)` and does not propagate loss as a business failure.

- [x] **Step 1: Add Micrometer Core**

```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-core</artifactId>
</dependency>
```

- [x] **Step 2: Add fixed enums and safe capacity failure**

```java
public enum QueueFullPolicy { DROP_OLDEST, DROP_NEWEST }
public enum QueueOfferResult { ENQUEUED, DROPPED_OLDEST, DROPPED_NEWEST, CLOSED }
public enum QueueState { OPEN, DRAINING, CLOSED }
enum QueueDropReason { FULL, CLOSED }

public final class QueueConfigurationException extends IllegalArgumentException {
    public QueueConfigurationException() {
        super("ST_CONFIG_RANGE: springagentops.export.queue.capacity");
    }
    public String code() { return "ST_CONFIG_RANGE"; }
    public String propertyName() { return "springagentops.export.queue.capacity"; }
}
```

- [x] **Step 3: Add the diagnostics boundary**

`QueueDiagnostics` exposes only `void dropped(QueueDropReason reason)` and a no-op factory. `MicrometerQueueDiagnostics` registers:

```java
Gauge.builder("springagentops.queue.size", queue, BoundedTelemetryQueue::size)
        .register(registry);
Counter.builder("springagentops.queue.dropped")
        .tags("policy", policy.name(), "reason", reason.name())
        .register(registry);
```

Create counters only for the configured policy and the two fixed reasons.

- [x] **Step 4: Implement the minimal queue**

Use an `ArrayDeque<CompletedSpanRecord>`, a non-fair `ReentrantLock`, immutable capacity/policy, and state initialized to `OPEN`. The atomic offer decision is:

```java
if (state != QueueState.OPEN) {
    result = QueueOfferResult.CLOSED;
    reason = QueueDropReason.CLOSED;
}
else if (records.size() < capacity) {
    records.addLast(record);
    result = QueueOfferResult.ENQUEUED;
}
else if (policy == QueueFullPolicy.DROP_NEWEST) {
    result = QueueOfferResult.DROPPED_NEWEST;
    reason = QueueDropReason.FULL;
}
else {
    records.removeFirst();
    records.addLast(record);
    result = QueueOfferResult.DROPPED_OLDEST;
    reason = QueueDropReason.FULL;
}
```

Increment diagnostics after unlocking. `poll()` closes a drained `DRAINING` queue. `close()` changes `OPEN` to `DRAINING` or `CLOSED` based on emptiness.

- [x] **Step 5: Add queue types to the framework-boundary test**

Add public/internal queue types to `CORE_BOUNDARY_TYPES`; Micrometer is allowed, Spring AI and Spring Boot remain forbidden.

- [x] **Step 6: Verify GREEN**

Run the focused T050 command. Expected: all policy/lifecycle tests pass, the gauge follows queue size, and each tested drop counter equals one.

### Task 3: T051 Starter Configuration and Metadata

**Files:**
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/autoconfigure/BoundedQueueAutoConfigurationTest.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/contract/ConfigurationMetadataTest.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/pom.xml`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsProperties.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsAutoConfiguration.java`

**Interfaces:**
- `springagentops.export.queue.capacity`, integer, default `8192`.
- `springagentops.export.queue.full-policy`, enum, default `DROP_OLDEST`.
- Enabled auto-configuration creates one queue and uses an application registry when present.

- [x] **Step 1: Write failing auto-configuration tests**

```java
@Test
void enabledStarterCreatesConfiguredQueueAndUsesApplicationRegistry() {
    SimpleMeterRegistry meters = new SimpleMeterRegistry();
    runner.withBean(MeterRegistry.class, () -> meters)
            .withPropertyValues(
                    "springagentops.export.queue.capacity=2",
                    "springagentops.export.queue.full-policy=DROP_NEWEST")
            .run(context -> {
                BoundedTelemetryQueue queue = context.getBean(BoundedTelemetryQueue.class);
                assertThat(queue.capacity()).isEqualTo(2);
                queue.offer(record("first"));
                queue.offer(record("second"));
                assertThat(queue.offer(record("third")))
                        .isEqualTo(QueueOfferResult.DROPPED_NEWEST);
                assertThat(meters.find("springagentops.queue.size").gauge()).isNotNull();
            });
}

@Test
void invalidCapacityFailsWithSafePropertyOnly() {
    runner.withPropertyValues("springagentops.export.queue.capacity=0")
            .run(context -> assertThat(rootCause(context.getStartupFailure()))
                    .isInstanceOf(QueueConfigurationException.class)
                    .hasMessage("ST_CONFIG_RANGE: springagentops.export.queue.capacity"));
}
```

- [x] **Step 2: Extend the metadata test RED**

Require capacity type `java.lang.Integer`, default `8192`, and a description. Require the full-policy enum type, Spring Boot's normalized default `drop-oldest`, a description, and exact value hints `DROP_OLDEST` and `DROP_NEWEST`. Run both tests and record the failure before production edits.

- [x] **Step 3: Add nested queue properties**

```java
private final Export export = new Export();

static final class Export {
    private final Queue queue = new Queue();
    public Queue getQueue() { return queue; }
}

static final class Queue {
    private int capacity = 8192;
    private QueueFullPolicy fullPolicy = QueueFullPolicy.DROP_OLDEST;
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public QueueFullPolicy getFullPolicy() { return fullPolicy; }
    public void setFullPolicy(QueueFullPolicy fullPolicy) {
        this.fullPolicy = fullPolicy;
    }
}
```

- [x] **Step 4: Create the enabled queue bean**

Add direct Micrometer Core dependency. Use `ObjectProvider<MeterRegistry>.getIfAvailable()` and select the queue's no-registry constructor when absent; never create a private registry.

- [x] **Step 5: Verify starter GREEN**

```powershell
.\mvnw.cmd -pl sdk/spring-agentops-spring-boot-starter -am '-Dtest=BoundedQueueAutoConfigurationTest,ConfigurationMetadataTest,DisabledStarterHasZeroSideEffectsTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: configured/default queue, safe invalid capacity, disabled starter, and generated metadata tests pass.

### Task 4: T052 Concurrency, Invariants, and Cardinality REFACTOR

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/BoundedQueueConcurrencyTest.java`
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/QueueMetricsCardinalityTest.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/BoundedTelemetryQueue.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/MicrometerQueueDiagnostics.java`

- [x] **Step 1: Add property-style sequential invariant tests**

For capacities `1, 2, 3, 8`, both policies, and 100 deterministic offers/polls, maintain a reference `ArrayDeque` and assert after every operation:

```java
assertThat(queue.size()).isBetween(0, capacity);
assertThat(queue.size()).isEqualTo(model.size());
```

Drain both and assert identical record names with no duplicate queue ownership.

- [x] **Step 2: Add producer/consumer/close race tests**

Use a fixed pool, one start latch, four producers, one consumer, capacity 32, and bounded `Future.get` calls. Fail if a drained name is duplicated. Race close with producers; after `close()` returns, every new offer must return `CLOSED`, draining must terminate, and final state must be `CLOSED`.

- [x] **Step 3: Add exact meter allowlist test**

Force `FULL` and `CLOSED` drops with records containing trace/span/content/endpoint/service/exception canaries, then inspect every meter ID:

```java
assertThat(ids).allSatisfy(id -> {
    assertThat(id.getName()).isIn(
            "springagentops.queue.size",
            "springagentops.queue.dropped");
    assertThat(id.getTags()).allSatisfy(tag -> {
        assertThat(tag.getKey()).isIn("policy", "reason");
        assertThat(tag.getValue()).isIn(
                "DROP_OLDEST", "DROP_NEWEST", "FULL", "CLOSED");
    });
});
```

Assert every canary is absent from `ids.toString()`.

- [x] **Step 4: Refactor while green**

Extract helpers only when they clarify invariants. Keep metric increments outside mutation critical sections and retain exactly one queue lock.

- [x] **Step 5: Verify T052**

```powershell
.\mvnw.cmd -pl sdk/spring-agentops-sdk-core -am '-Dtest=BoundedQueueDropPolicyTest,BoundedQueueConcurrencyTest,QueueMetricsCardinalityTest,CoreBoundaryIsFrameworkNeutralTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: all policy, concurrency, lifecycle, cardinality, and boundary tests pass.

### Task 5: Traceability, Full Verification, and Commit

**Files:**
- Modify: `specs/002-spring-boot-starter/tasks.md`
- Modify: `docs/superpowers/specs/2026-07-21-bounded-telemetry-queue-design.md`
- Modify: `docs/superpowers/plans/2026-07-21-bounded-telemetry-queue.md`

- [x] **Step 1: Mark only T050-T052 complete**

Change the three Slice 5 checkboxes to `[x]`. Change design status to `Approved and implemented`; mark plan steps `[x]` only after their commands succeed.

- [x] **Step 2: Run complete verification**

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress test
python -m unittest discover -s tools\contract-validation -p 'test_*.py' -v
python .\tools\contract-validation\validate_contracts.py
git diff --check
```

Expected: Maven reactor success with zero failures, Python unit success, complete contract validation success, and no whitespace errors.

- [x] **Step 3: Review the final diff against T050-T052**

Confirm there is no worker, HTTP, batch, retry, or unrelated refactor. Verify metric tag construction uses only enum names.

- [x] **Step 4: Commit the completed slice**

```powershell
git add -- docs/superpowers/plans/2026-07-21-bounded-telemetry-queue.md docs/superpowers/specs/2026-07-21-bounded-telemetry-queue-design.md sdk/spring-agentops-sdk-core sdk/spring-agentops-spring-boot-starter specs/002-spring-boot-starter/tasks.md
git commit -m "Implement bounded telemetry queue"
```
