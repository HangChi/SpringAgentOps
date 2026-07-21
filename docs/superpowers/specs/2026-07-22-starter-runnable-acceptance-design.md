# Starter Runnable Acceptance Design

- Date: 2026-07-22
- Scope: T090–T093 for `002-spring-boot-starter`
- Status: Approved for implementation

## Goal

Provide one reproducible command, `./mvnw -Pstarter-acceptance verify` (or `./mvnw.cmd` on Windows), that proves the supported Spring AI patch range, synchronous-path performance and non-blocking behavior, the three Quick Start scenarios through a real HTTP stub, and the ordinary repository test suite.

## Constraints

- Keep Java 21, Spring Boot 3.5.x, and Spring AI 1.1.x as the supported line.
- Test the contract-pinned Spring AI floor `1.1.0` and current supported patch `1.1.7`.
- Measure incremental synchronous Observation overhead against an Observation-only baseline; require P95 at most 1 ms and P99 at most 5 ms.
- The business thread must not perform or wait for network, GZIP, retry sleep, disk I/O, or worker completion.
- Quick Start acceptance uses a loopback HTTP stub and no real Ingestion service or credential.
- Content capture stays disabled unless explicitly enabled. Test credentials and content are canaries, never real secrets.
- Do not add a published module or change the public API.

## Approaches Considered

### 1. CI-only version matrix

Run ordinary Maven tests in two CI jobs with different `spring-ai.version` values. This is simple but does not meet the requirement that a developer can execute all acceptance evidence with one local command.

### 2. Dedicated JMH and compatibility modules

Add published-looking benchmark and compatibility modules. This gives rich reports but expands the reactor and artifact surface for three small release gates. It also makes the Quick Start path separate from the shipped Starter composition root.

### 3. Acceptance Maven profile with executable probes — selected

Add a `starter-acceptance` profile to the existing Starter test module. Failsafe runs acceptance-only integration tests after ordinary Surefire tests. One compatibility test launches clean nested Maven Wrapper builds for `1.1.0` and `1.1.7`; the nested builds do not activate the acceptance profile, preventing recursion. Two other tests run the performance/blocking probes and HTTP-stub Quick Start scenarios in-process. CI also exposes the two-version matrix directly for faster diagnosis.

This keeps the default `test` loop fast, provides a single local acceptance command, and avoids adding production artifacts.

## Architecture

### Maven acceptance entry point

The Starter POM defines profile `starter-acceptance`. When enabled, Maven Failsafe discovers only classes ending in `AcceptanceIT`, executes them during `integration-test`, and fails the build during `verify` if any gate fails. The outer reactor still runs all existing unit and contract tests before acceptance tests, so the command itself is the T093 full-repository test entry point.

### Compatibility matrix probe

`SpringAiCompatibilityAcceptanceIT` locates the repository Maven Wrapper in a platform-neutral way and starts two subprocesses from the repository root:

1. `test -Dspring-ai.version=1.1.0`
2. `test -Dspring-ai.version=1.1.7`

Each subprocess runs the real three-module reactor. It captures bounded diagnostic output, applies a finite timeout, reports the failed version without leaking environment values, and never passes `starter-acceptance`, so the process cannot recursively invoke itself. The probe additionally reads the checked-in compatibility manifest and rejects divergence between its declared `ci` versions and the executed versions.

### Performance and blocking probe

`SynchronousPathPerformanceAcceptanceIT` constructs real Spring AI Observation contexts and the real ChatModel handler with content capture disabled. After warmup, it records paired baseline and instrumented durations, derives non-negative incremental samples, sorts them, and checks nearest-rank P95/P99 against 1 ms/5 ms.

The same acceptance class uses a real `TelemetryRuntime` whose worker is held inside a deliberately blocking `TraceTransport`. After confirming the worker is blocked, it completes another Observation on a named business executor and requires prompt completion. The transport records its caller thread, proving the blocking operation ran only on the telemetry worker rather than the business thread.

Performance output includes sample count, P95, and P99 in microseconds so failures are actionable. Warmup and sample sizes are fixed for repeatability; the broad contractual limits, rather than exact nanosecond comparisons, are the release gate.

### HTTP-stub Quick Start

`QuickStartHttpStubAcceptanceIT` starts a JDK loopback `HttpServer`, boots the actual Starter auto-configuration with a short export interval, and drives the auto-configured handlers through public Spring AI Observation APIs. The stub records request bodies and headers and returns 202.

It verifies three scenarios:

1. A completed ChatModel Observation produces an HTTP request containing a schema-valid MODEL Span with model, status, and token data.
2. A Tool Observation that throws a business exception preserves the exact exception while the HTTP request contains an ERROR TOOL Span.
3. With default capture settings, model and tool canary content are absent and exported Content states are `NOT_CAPTURED`.

Each scenario waits with a finite deadline and closes its application context and HTTP server in `finally`/resource scopes. Failures report scenario and safe structural facts only.

## CI and Documentation

A dedicated Starter workflow runs normal tests as a Spring AI `1.1.0`/`1.1.7` matrix and runs `-Pstarter-acceptance verify` on the current supported patch. The compatibility contract remains the version source of truth.

T093 updates:

- `tasks.md` with executed evidence for T090–T093;
- `traceability.md` with concrete acceptance class names and Merge Ready status;
- a new Merge Ready checklist with command and observed evidence;
- `quickstart.md` with the runnable local command and expected success signals;
- a release compatibility note declaring Java 21, Spring Boot `[3.5.0,3.6.0)`, tested Spring AI `1.1.0` and `1.1.7`, and explicit exclusion of Spring AI 2.x milestones.

## Failure Handling

- Compatibility subprocess timeout or non-zero exit fails the exact matrix cell.
- Performance samples are reported without payloads, IDs, API keys, or exception messages.
- HTTP stub waits are bounded; unexpected requests, missing headers, invalid JSON, or missing scenarios fail acceptance.
- All spawned processes, executors, application contexts, runtime workers, and HTTP servers are closed on both success and failure.

## Test Strategy and TDD Order

1. Add a contract test that requires the `starter-acceptance` Maven profile and exact version matrix; observe RED before changing the POM.
2. Add compatibility acceptance behavior; observe RED because the runner/manifest binding is absent, then implement the minimal runner.
3. Add the performance and blocking acceptance test; observe RED before adding its reusable measurement/probe support.
4. Add the Quick Start HTTP-stub acceptance test; observe RED on missing end-to-end harness behavior, then complete the minimal harness.
5. Run the profile, update documentation/checklists from actual results, run contract validation and the full repository suite, and commit only after all gates pass.

## Out of Scope

- Spring AI 2.x compatibility.
- A general-purpose benchmark distribution or published JMH artifact.
- Real Ingestion deployment, Docker Compose, or external credentials.
- Runtime version detection or reflective adaptation.
