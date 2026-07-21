# Batch Export Chain Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete T060–T063 by assembling schema-valid trace batches and exporting immutable bytes with optional GZIP, bounded retries, stable idempotency keys, and terminal-response handling.

**Architecture:** Keep batching and retry orchestration in the framework-neutral core module. A stateful internal assembler drains the existing bounded queue for one immutable resource, groups records by trace ID, and holds one overflow record for the next batch. An immutable export batch owns the serialized bytes and idempotency key; a worker creates immutable transport requests and retries only I/O, HTTP 429, and HTTP 503 without reserializing or recompressing.

**Tech Stack:** Java 21, Jackson, JUnit 5, AssertJ, Maven Wrapper.

## Global Constraints

- Queue producers remain non-blocking and perform no serialization, compression, DNS, connection, or HTTP I/O.
- Configured batch limits cannot exceed 100 traces, 5,000 spans total, or 1,000 spans per trace.
- Captured content is limited to 64 KiB per value and 1 MiB per batch.
- A retry reuses the exact uncompressed payload bytes, transmitted body bytes, and 16–128 character idempotency key.
- Only I/O failures, HTTP 429, and HTTP 503 are retryable; HTTP 207, 400, 401, 409, 413, 415, and 500 are terminal.
- GZIP is performed by the worker, never on the producer path.

---

### Task 1: Resource/trace batch assembly

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/BatchLimits.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/ExportBatch.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/TraceBatchAssembler.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/TraceBatchJsonSerializer.java`
- Test: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/TraceBatchAssemblerContractTest.java`

**Interfaces:**
- Consumes: `BoundedTelemetryQueue.poll()`, `CompletedSpanRecord`, `ResourceIdentity`, and `TelemetryIdGenerator.newIdempotencyKey()`.
- Produces: `Optional<ExportBatch> assembleNext(Instant sentAt)`; `ExportBatch` exposes immutable payload bytes, key, trace count, span count, content-byte count, and creation time.

- [x] **Step 1: Write the failing contract tests**

  Add tests that enqueue interleaved records, assert one trace envelope per trace ID, assert deterministic span order, and assert configured trace/span/content thresholds split batches without losing the overflow record. Validate every payload against the copied 001 JSON Schema.

- [x] **Step 2: Run the tests to verify RED**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am -Dtest=TraceBatchAssemblerContractTest '-Dsurefire.failIfNoSpecifiedTests=false' test`

  Expected: compilation fails because `BatchLimits`, `ExportBatch`, and `TraceBatchAssembler` do not exist.

- [x] **Step 3: Implement minimal assembly**

  Validate limits in `BatchLimits`; keep one deferred record in the assembler when adding it would exceed a boundary; group accepted records in insertion-ordered maps; serialize the complete group once; derive trace timing/status/root fields from its spans; defensively copy all byte arrays.

- [x] **Step 4: Run the tests to verify GREEN**

  Run the command from Step 2. Expected: all `TraceBatchAssemblerContractTest` tests pass.

### Task 2: GZIP and immutable retry identity

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/ExportRequest.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/TraceTransport.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/TransportException.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/TransportResult.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/BatchExportWorker.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/RetryPolicy.java`
- Test: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/BatchRetryKeepsBytesAndKeyTest.java`

**Interfaces:**
- Consumes: `ExportBatch`, `TraceTransport.send(ExportRequest)`, a bounded `RetryPolicy`, and an injected internal sleeper.
- Produces: `BatchExportResult exportNextBatch(Instant sentAt)` and a public immutable `ExportRequest` containing uncompressed payload, transmitted body, content encoding, and idempotency key.

- [x] **Step 1: Write failing retry tests**

  Cover I/O, HTTP 429, and HTTP 503 followed by HTTP 202. Capture each request in a fake transport and assert every attempt has identical uncompressed bytes, encoded body, and key. When GZIP is enabled, decompress the body and compare it to the uncompressed payload.

- [x] **Step 2: Run the tests to verify RED**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am -Dtest=BatchRetryKeepsBytesAndKeyTest '-Dsurefire.failIfNoSpecifiedTests=false' test`

  Expected: compilation fails because the transport and worker types do not exist.

- [x] **Step 3: Implement bounded retry orchestration**

  Compress a batch once, create one immutable request, classify only I/O/429/503 as retryable, honor a bounded non-negative `Retry-After`, otherwise use capped exponential backoff, and stop at `maxAttempts`.

- [x] **Step 4: Run the tests to verify GREEN**

  Run the command from Step 2. Expected: all retry tests pass.

### Task 3: Terminal response matrix

**Files:**
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/BatchExportWorker.java`
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/BatchTerminalResponseTest.java`

**Interfaces:**
- Consumes: HTTP status results from `TraceTransport`.
- Produces: `ACCEPTED`, `PARTIAL`, `TERMINAL`, or exhausted `TERMINAL` with an attempt count and safe status code only.

- [x] **Step 1: Write failing terminal-response tests**

  Parameterize HTTP 207, 400, 401, 409, 413, 415, and 500. Assert each makes exactly one transport call; assert 207 maps to `PARTIAL`, and the others map to `TERMINAL`. Add a retry-exhaustion assertion.

- [x] **Step 2: Run the tests to verify RED**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am -Dtest=BatchTerminalResponseTest '-Dsurefire.failIfNoSpecifiedTests=false' test`

  Expected: at least one terminal classification assertion fails before the complete matrix is implemented.

- [x] **Step 3: Complete the status classifier**

  Map 202 to `ACCEPTED`, 207 to `PARTIAL`, 429/503 to retry, and every other status to `TERMINAL`; do not retain response bodies or exception messages.

- [x] **Step 4: Run focused and full verification**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am test`

  Then run:
  `./mvnw.cmd --batch-mode --no-transfer-progress test`

  Expected: both commands exit 0 with no failed tests.

### Task 4: Traceability and commit

**Files:**
- Modify: `specs/002-spring-boot-starter/tasks.md`
- Modify: `specs/002-spring-boot-starter/traceability.md`

- [x] **Step 1: Mark T060–T063 complete**

  Check the four task boxes and change the FR-ST-010/011 traceability evidence from planned to the concrete batch assembler, retry, GZIP, and terminal-response tests.

- [x] **Step 2: Review the exact diff**

  Run `git diff --check`, `git status --short`, and `git diff --stat`. Confirm there are no unrelated changes or generated build outputs.

- [x] **Step 3: Commit**

  Stage only the plan, core implementation/tests, and task/traceability updates, then commit with `Complete batch export and retry chain`.
