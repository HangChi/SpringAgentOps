# ChatModel Observation RED Design

**Date:** 2026-07-21
**Feature:** `002-spring-boot-starter`
**Task:** T020 RED
**Status:** Approved

## Goal

Define one failing integration test proving that a completed, real Spring AI
`ChatModelObservationContext` must produce one JSON Schema-valid 001 `MODEL`
Span. T020 stops after observing the intended RED; production implementation
belongs to T021.

## Chosen Approach

The test will drive a real Spring AI chat-model Observation context through a
Micrometer `ObservationRegistry`. It will not invoke a complete `ChatModel`
implementation or replace the framework context with a project-owned fixture.

Alternatives considered:

1. A normalized project-owned input would reduce dependencies, but would not
   prove compatibility with Spring AI's Observation API.
2. A fake `ChatModel` call would be closer to end-to-end behavior, but would
   add provider-style setup and unrelated execution behavior before the
   observation adapter exists.
3. The chosen direct-context integration exercises the stable framework seam
   while keeping the RED deterministic and narrowly scoped.

## Module Boundary

`spring-agentops-spring-ai` may depend on Spring AI and on
`spring-agentops-sdk-core`. `spring-agentops-sdk-core` must not depend on any
Spring AI type.

The wished-for T021 boundary is:

```text
ChatModelObservationContext
  -> ChatModel observation handler (spring-ai module)
  -> immutable CompletedSpanRecord (core module)
  -> synchronous CompletedSpanSink ingest port (core module)
  -> core TraceBatch serializer
  -> 001 JSON Schema validation in the test
```

Cross-module implementation types will live under an internal namespace. They
may be Java-public where required for Maven module linkage, but they are not
added to the approved user extension interface list.

## RED Test Arrangement

The integration test will live in `spring-agentops-spring-ai` and use:

- a real `ObservationRegistry`;
- Spring AI's `ChatModelObservationDocumentation.CHAT_MODEL_OPERATION`;
- a `ChatModelObservationContext` built with a prompt and provider;
- a completed `ChatResponse` containing response model metadata and prompt,
  completion, and total token counts;
- deterministic trace/span IDs and timestamps supplied at the project boundary;
- an in-memory collecting sink at the external output boundary only;
- the approved `trace.schema.json` loaded as a test resource with Draft 2020-12
  format assertions enabled.

The test will start the Observation, set the completed response on the context,
and stop the Observation. It will then serialize the single captured record as
a minimal valid TraceBatch and validate the resulting JSON.

## Assertions

The single public-behavior test will require:

- exactly one completed record is emitted after Observation stop;
- the serialized batch has no JSON Schema violations;
- the emitted Span has `type = MODEL`;
- trace ID, span ID, start time, end time, and non-error status are present;
- `gen_ai.operation.name` and `gen_ai.request.model` are present;
- available input and output token counts are preserved; Spring AI's total is
  not exported under an unapproved `gen_ai.usage.total_tokens` attribute;
- prompt and completion content are represented as `NOT_CAPTURED`, not copied
  into attributes;
- no record is emitted before the Observation has stopped.

## Expected RED

T020 will introduce only test dependencies, test resources, and the integration
test. The focused Maven command must fail because the wished-for core record,
serializer/sink boundary, and Spring AI Observation handler do not yet exist.
Dependency resolution, missing contract resources, malformed fixtures, or test
syntax failures do not count as the intended RED.

## Error and Optional-Data Boundary

This test covers a successful completed response with all approved metadata
present. Missing optional metadata, framework patch differences, streaming,
error mapping, and failure isolation are deferred to T022 and later slices.
The test does not permit adapter errors to affect a business call, but T020 does
not yet implement or exercise that failure boundary.

## Out of Scope

- T021 production record, serializer, sink, and handler implementation;
- Tool Calling observations;
- queue capacity and drop policies;
- content capture and redaction;
- batch worker, HTTP, GZIP, retry, and idempotency;
- trace-context concurrency and generated-ID fallback;
- Starter auto-configuration and user Bean back-off.

## Acceptance Evidence

T020 is complete when:

1. the test compiles far enough to prove all external Spring AI and schema test
   dependencies/resources are correctly wired;
2. the focused test fails only because the project-owned T021 boundary is
   absent;
3. existing Maven and Python contract baselines remain unchanged outside the
   intentionally failing focused T020 command;
4. the failing test and dependency/resource wiring are committed separately
   from T021 production code.
