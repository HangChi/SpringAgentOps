# Content Protection Design

**Date:** 2026-07-21
**Feature:** `002-spring-boot-starter`
**Tasks:** T040-T043
**Status:** Approved approach B, pending written-spec review

## Goal

Implement the complete content-security slice: content access is disabled by
default, enabled content is irreversibly redacted before it reaches the
`CompletedSpanSink`, structured rules fail closed, and all rules and limits are
validated before they can run on an Observation thread.

## Scope

This design completes T040 through T043 only. A `CompletedSpanSink` is the
queue-entry seam for this slice; the bounded queue itself remains T050-T052.
Exporter logging, HTTP authentication, and general diagnostics remain later
slices, but secret-canary tests scan every surface currently present: the
normalized record, serialized payload, thrown configuration errors, captured
process output, and Micrometer meter identifiers/tags.

## Public Core API

Core adds the approved framework-neutral extension point:

```java
public interface ContentRedactor {
    RedactionResult redact(ContentCandidate candidate);
}
```

`ContentCandidate` is an immutable value containing:

- a source (`MODEL_INPUT`, `MODEL_OUTPUT`, `TOOL_ARGUMENTS`, or `TOOL_RESULT`);
- a format (`TEXT`, `JSON`, `HTTP_HEADERS`, or `URI`);
- a media type;
- a string value copied out of the framework adapter.

`RedactionResult` is a sealed result with `Captured(mediaType, value)` and
`NotCaptured(reason)`. Reasons are the fixed low-cardinality set `DISABLED`,
`SOURCE_UNAVAILABLE`, `REDACTION_FAILED`, `LIMIT_EXCEEDED`, and
`UNSUPPORTED_TYPE`. A non-captured result cannot retain the source value.

The internal `CaptureContent` model carries the same state into
`CompletedSpanRecord`. The serializer emits `state`, and emits `mediaType` and
`value` only for `CAPTURED`. The local reason is never serialized.

## Capture Boundary

The Spring AI module adds an `ObservationContentMapper`. It accepts a disabled
or enabled policy and maps a `Supplier<ContentCandidate>` to `CaptureContent`.
The supplier is essential: when capture is disabled, it is never invoked, so
the adapter does not read Spring AI prompt, completion, tool arguments, or tool
result accessors.

Existing three-argument handler constructors remain source compatible and use
the disabled policy. New handler constructors accept an enabled content mapper.
ChatModel maps prompt/completion, while Tool Calling maps arguments/result.
Extraction, redaction, size enforcement, and sink delivery all remain inside
the existing telemetry failure boundary.

If source extraction is unavailable, redaction throws, the result is invalid,
or the serialized content exceeds the limit, the mapper returns
`NOT_CAPTURED` with a safe reason. It never propagates the source value through
an exception message.

## Default Redactor

`DefaultContentRedactor` is an internal core implementation constructed from
immutable `RedactionRules`. It replaces every match with the constant
`[REDACTED]` and never exposes the matched substring.

Rules execute in this order:

1. case-insensitive fixed JSON field names;
2. compiled JSON Paths;
3. case-insensitive HTTP header names;
4. case-insensitive URI query parameter names;
5. compiled regular expressions over remaining string values.

JSON fixed-field traversal is recursive through objects and arrays. The JSON
Path subset is deterministic and documented: root `$`, dot or bracket property
segments, numeric array indexes, and array wildcard `[*]`. Unsupported or
malformed paths fail startup with code `ST_CONFIG_REDACTION_RULE` and the
property name only.

Header rules operate only on `HTTP_HEADERS` candidates and replace the value
after a matching field name. Query rules operate only on `URI` candidates and
replace matching query values without decoding a secret into diagnostics.
Malformed JSON, headers, or URI input fails closed to `NOT_CAPTURED`.

Regex rules use precompiled Java patterns after a safety check rejects blank or
oversized rules, backreferences, lookarounds, and nested quantifiers. Combined
with the 64 KiB content ceiling, this provides the bounded MVP path without a
new regex engine dependency.

## Configuration and Startup

`SpringAgentOpsProperties` gains nested `capture.content` and redaction lists
matching the approved configuration contract. Defaults are content disabled,
the fixed sensitive field names `password`, `token`, `authorization`, and
`cookie`, header names `authorization` and `cookie`, and empty JSON Path,
query, and regex lists.

When the Starter is enabled, auto-configuration constructs the default
redactor from those properties under `@ConditionalOnMissingBean`. Construction
compiles and validates all rules. Invalid rules fail context startup with
`ST_CONFIG_REDACTION_RULE` plus the configuration property name; messages never
include a rule, content, or API-key value. Custom `ContentRedactor` back-off is
established here and will be exercised again with the other extension points in
T081.

The Starter does not enable any Spring AI global prompt/completion Observation
attributes. Content is read only by the explicit adapter mapper.

## Limits and Performance

The client enforces the 001 single-Content limit of 64 KiB using the UTF-8 JSON
serialization size of the captured `value`. It also enforces the configuration
schema limits of at most 128 rules per list and at most 1,024 characters per
rule. JSON traversal stops beyond 64 nested containers. Exceeding a runtime
content or nesting limit returns `NOT_CAPTURED` with `LIMIT_EXCEEDED`; invalid
configuration fails startup.

T043 uses a deterministic JUnit timeout smoke test over maximum-sized valid
input and compiled rules. It is a regression guard for accidental repeated
compilation or unbounded traversal, not the final percentile benchmark; the
P95/P99 benchmark remains T091.

## Test Strategy

T040 creates `ContentRedactedBeforeQueueTest` before production changes. It
uses real ChatModel and Tool Calling Observations and a collecting sink.

- A focused disabled-policy case uses a tripwire supplier to prove the source
  is not read. Real ChatModel and Tool observations with default handlers must
  produce only `NOT_CAPTURED`.
- Enabled capture uses fixed-field and regex canaries; the sink sees only
  `CAPTURED` redacted values.
- Raw canaries must be absent from the normalized records, serialized schema-
  valid payloads, process output, meter identifiers, and meter tags.
- The initial test must fail because the approved content API and mapper do not
  yet exist.

T041 supplies the minimal immutable content model, serializer mapping,
fixed-field/regex redactor, and Chat/Tool adapter integration until T040 turns
green.

T042 adds one RED-GREEN case at a time for JSON Path, header name, query
parameter name, malformed structured input, and a throwing custom redactor.
Every failure case must become `NOT_CAPTURED` without leaking its canary.

T043 verifies eager compilation, safe configuration errors, list/rule/content
limits, maximum-depth traversal, the timeout smoke test, configuration metadata,
and custom-redactor back-off. It then removes duplication while keeping the
whole reactor green.

## Out of Scope

The bounded queue and its drop metrics, batch-wide 1 MiB content accounting,
HTTP transport, API-key holder, Actuator diagnostics, and JMH percentile
benchmark are intentionally deferred to their existing later tasks.
