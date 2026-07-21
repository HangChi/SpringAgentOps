# Tool Observation Failure Isolation Design

**Date:** 2026-07-21
**Feature:** `002-spring-boot-starter`
**Tasks:** T030-T032
**Status:** Approved by the accepted feature specification and the user's request to complete T030-T032

## Goal

Convert a failed Spring AI Tool Calling Observation into one schema-valid
`ERROR` TOOL Span without swallowing, replacing, or rethrowing the host
business exception, even when the telemetry sink itself fails.

## Architecture

The Spring AI module adds a dedicated `ToolCallingObservationHandler`. It uses
only the public `ToolCallingObservationContext` API, records the required
`execute_tool` operation and tool name, and never reads tool arguments or
results while content capture is disabled.

Core extends `CompletedSpanRecord` with an optional `errorType`. The record
requires a non-blank error type exactly when status is `ERROR`.
`TraceBatchJsonSerializer` emits the 001 `error` object with only `type`; it
never emits the exception message or stack trace in this slice.

All handler callbacks execute through a package-private telemetry failure
boundary. Non-fatal mapping and sink failures are suppressed so they cannot
change host behavior. `VirtualMachineError` and `ThreadDeath` remain fatal and
are rethrown.

T032 extracts one `ObservationStatusMapper` used by both ChatModel and Tool
handlers. It derives `OK` when the Observation has no error and `ERROR` plus
the exception class name when it does. The same error type is used for the
core error object and the approved `error.type` attribute.

## Data Flow

```text
ToolCallingObservationContext start
  -> capture generated IDs and start time
business tool throws original exception
  -> Micrometer records the same Throwable on the context
ToolCallingObservationContext stop
  -> map TOOL/INTERNAL + execute_tool + tool name
  -> map ERROR + exception class name, omit message
  -> sink.accept(completed record) inside failure boundary
caller receives the original business exception
```

## Tests

- A real Micrometer Observation runs a throwing tool callback.
- A collecting sink records the span and then throws its own telemetry error.
- The caller must receive the exact original exception instance.
- The recorded span must validate against the 001 Schema as `ERROR`/`TOOL`.
- Tool arguments, results, exception message, and stack trace must be absent.
- A ChatModel regression proves sink failure no longer escapes its handler.
- Existing successful MODEL mapping remains green.

## Out of Scope

Trace-context reuse, parent span extraction, tool-call IDs unavailable from the
public context, content capture/redaction, diagnostics counters, queueing, and
transport remain later slices.
