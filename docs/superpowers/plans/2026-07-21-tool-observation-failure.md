# Tool Observation Failure Isolation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete T030-T032 with schema-valid failed TOOL spans, preserved business exceptions, and shared safe status/error mapping.

**Architecture:** A dedicated Spring AI Tool handler maps public Tool Calling Observation data to the framework-neutral core record. Core carries error type explicitly, while a shared status mapper and failure boundary keep MODEL and TOOL behavior consistent and host-safe.

**Tech Stack:** Java 21, Maven Wrapper 3.9.11, Spring AI 1.1.7, Micrometer Observation 1.15.x, Jackson, NetworkNT JSON Schema Validator, JUnit 5, AssertJ.

## Global Constraints

- Do not use subagents.
- Core must not depend on Spring AI.
- Use only public Spring AI Observation APIs; do not use reflection.
- Tool arguments, results, exception message, and stack trace remain unrecorded.
- Non-fatal telemetry failures must not alter host results or exceptions.
- Queue, transport, diagnostics counters, content capture, and trace context are out of scope.

---

### Task 1: T030 Failed Tool RED

**Files:**
- Create: `sdk/spring-agentops-spring-ai/src/test/java/io/springagentops/springai/contract/FailedToolPreservesBusinessExceptionTest.java`
- Modify: `sdk/spring-agentops-spring-ai/src/test/java/io/springagentops/springai/contract/CompletedChatModelObservationProducesModelSpanTest.java`

**Interfaces:**
- Consumes: Spring AI `ToolCallingObservationContext` and Micrometer `Observation.observeChecked`.
- Produces: the desired `ToolCallingObservationHandler(CompletedSpanSink, TelemetryIdGenerator, Clock)` boundary.

- [x] **Step 1: Write the failed Tool integration test**

Create a real Tool Calling Observation for `inventory_lookup`. Run a callback
that throws one `InventoryUnavailableException`. Use a sink that appends the
record and then throws a different telemetry exception. Assert identity of the
caller-visible business exception, one record, Schema validity, TOOL/ERROR
fields, exception class name, and absence of all secret messages/content.

- [x] **Step 2: Write the ChatModel failure-boundary regression**

Register the existing ChatModel handler with a sink that throws. Complete and
stop a successful ChatModel Observation, asserting `stop()` does not throw.

- [x] **Step 3: Verify RED**

Run:

```powershell
.\mvnw.cmd --settings C:\tmp\springagentops-maven-central-settings.xml --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-ai -am -Dtest=FailedToolPreservesBusinessExceptionTest,CompletedChatModelObservationProducesModelSpanTest '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: compilation fails only because `ToolCallingObservationHandler` is
absent. After temporarily selecting only the ChatModel test, its new regression
fails because sink failure currently escapes `onStop`.

### Task 2: T031 Tool Mapping and Failure Boundary

**Files:**
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/CompletedSpanRecord.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/TraceBatchJsonSerializer.java`
- Create: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/TelemetryFailureBoundary.java`
- Create: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ToolCallingObservationHandler.java`
- Modify: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ChatModelObservationHandler.java`

**Interfaces:**
- `CompletedSpanRecord` gains `String errorType` immediately after `status`.
- `TelemetryFailureBoundary.run(Runnable)` suppresses non-fatal telemetry failures.
- Tool handler implements `ObservationHandler<ToolCallingObservationContext>`.

- [x] **Step 1: Add core error representation**

Require non-blank `errorType` for `ERROR`, forbid it for non-error status, and
serialize `error: {"type": ...}` only for ERROR records.

- [x] **Step 2: Implement Tool mapping**

Capture IDs/time on start. On stop, create a TOOL/INTERNAL record named
`execute_tool <toolName>` with `gen_ai.operation.name=execute_tool`,
`gen_ai.tool.name=<toolName>`, status/error from the context, and both contents
`NOT_CAPTURED`.

- [x] **Step 3: Add the outer failure boundary**

Wrap Tool and ChatModel `onStart`/`onStop` implementations. Rethrow only
`VirtualMachineError` and `ThreadDeath`; suppress other telemetry failures.

- [x] **Step 4: Verify GREEN**

Run the focused command from Task 1. Expected: all selected tests pass and the
failed Tool payload has no 001 Schema violations.

### Task 3: T032 Shared Status/Error Mapping

**Files:**
- Create: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ObservationStatusMapper.java`
- Modify: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ToolCallingObservationHandler.java`
- Modify: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ChatModelObservationHandler.java`
- Modify: `specs/002-spring-boot-starter/tasks.md`

**Interfaces:**
- `ObservationStatusMapper.from(Observation.Context)` returns `MappedStatus(code, errorType)`.

- [x] **Step 1: Extract the shared mapper**

Return `OK/null` without an Observation error and `ERROR/<class-name>` with an
error. Both handlers use the result and add `error.type` only for ERROR.

- [x] **Step 2: Preserve the safe error boundary**

Keep exception message and stack trace out of attributes and serialized error.
Run the focused tests after refactoring.

- [x] **Step 3: Mark T030-T032 complete**

Change only the three Slice 3 checkboxes to `[x]` after their tests pass.

- [x] **Step 4: Run final verification**

Run the full Maven reactor, Python contract regression and validator,
`git diff --check`, and the core Spring AI import scan. Expected: every command
exits zero and the worktree contains only T030-T032 changes.
