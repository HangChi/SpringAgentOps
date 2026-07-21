# Java Contract Baseline Design

## Goal

Complete feature-002 tasks T003 and T012 by making the approved 001 JSON Schema fixtures executable from Java and by locking the current Starter auto-configuration API surface before MODEL Span production code begins.

## Scope

The Java contract suite validates JSON Schema Draft 2020-12 behavior only:

- the canonical valid TraceBatch fixture;
- every `positiveCases` entry in `test-vectors.json`;
- every `schemaCases` entry, including its expected keyword and JSON Pointer path.

The existing Python contract suite remains the only implementation of `semanticCases`, OpenAPI response validation, repository link validation, and cross-field semantic rules. This batch does not duplicate those rules in Java.

T012 covers the API surface that exists after Slice 1. The promised auto-configuration top-level class must remain public with the exact FQCN declared by `public-api.json`; other compiled Starter top-level types introduced by this slice must not become public API.

## Architecture

`spring-agentops-sdk-core` owns `TracePayloadSchemaCompatibilityTest` because the future TraceBatch serializer belongs to core. The module receives the approved 001 Schema, valid fixture, and test vectors as test resources sourced directly from `specs/001-trace-event-contract/contracts`. The files are not copied into a second maintained source tree.

The test uses a Draft 2020-12-capable Java JSON Schema validator and Jackson in test scope only. No validator library becomes a production dependency. A focused test utility loads the canonical fixture, applies the portable mutation operations and the two Schema-specific builders, runs validation with format assertions enabled, and normalizes violations to keyword plus JSON Pointer path.

`spring-agentops-spring-boot-starter` owns `PublicApiSignatureTest`. It reads the approved Starter API snapshot as a test resource, verifies the exact auto-configuration FQCN and public modifier, scans compiled Starter top-level classes, and rejects unapproved public types. This is a source-tree bootstrap signature gate; binary compatibility comparison against released artifacts begins only after a releasable baseline artifact exists.

## Components

### TracePayloadSchemaCompatibilityTest

- Loads `trace.schema.json`, `examples/valid-trace-batch.json`, and `test-vectors.json` from the test classpath.
- Validates the unmodified canonical fixture.
- Applies each positive mutation and expects no violations.
- Applies each Schema-negative mutation or builder and expects at least one matching violation.
- Ignores `semanticCases` by design.

### TraceContractFixtures

- Exists only under `src/test/java`.
- Deep-copies the canonical fixture before each case.
- Supports `add`, `replace`, and `remove` JSON Pointer mutations.
- Supports `traceCountOverLimit` and `attributeCountOverLimit`, the only builders referenced by `schemaCases`.
- Fails with a case name and actionable mismatch if a vector introduces an unsupported operation or builder.

### PublicApiSignatureTest

- Loads `contracts/002/public-api.json` from the test classpath.
- Resolves `autoConfigurationClass` and confirms it is `public`.
- Enumerates compiled top-level classes under `io.springagentops.starter` and compares their public FQCNs with the current approved implemented surface.
- Excludes test output and nested/compiler-generated classes from the public top-level comparison.

## Data Flow

```text
001 Schema + canonical fixture + test-vectors.json
  -> Maven test resources
  -> Jackson JsonNode deep copy
  -> portable mutation or Schema builder
  -> Draft 2020-12 validator with format assertions
  -> normalized keyword/path assertion

002 public-api.json + compiled Starter classes
  -> reflection/class-file discovery
  -> public top-level FQCN set
  -> approved implemented API surface assertion
```

## Failure Handling

Missing resources, malformed JSON, unsupported mutation operations, unsupported builders, or invalid snapshot fields fail the relevant test immediately. Negative Schema cases fail if no violation matches both the approved keyword and path. Diagnostic messages include the case name and normalized violations but never payload content beyond contract fixture paths.

## Test-Driven Sequence

1. Add a focused Java contract test that calls the wished-for test fixture API and observe RED because that API does not exist.
2. Add only the test-scoped dependencies, shared test resources, and fixture utility required to make the complete Schema vector suite GREEN.
3. Add the API signature test and observe RED before implementing its class discovery/snapshot support.
4. Add the minimum test utility and Maven resource wiring required for GREEN.
5. Run the focused tests, the full Maven reactor, and the canonical Python contract suite.

## Non-goals

- No Java implementation of `semanticCases`.
- No generated DTOs or production serializer.
- No MODEL/TOOL Observation mapping.
- No queue, transport, retry, content capture, or configuration property implementation.
- No released-artifact binary comparison before a baseline artifact exists.
