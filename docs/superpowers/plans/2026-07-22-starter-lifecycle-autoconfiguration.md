# Starter Lifecycle and Complete Auto-configuration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. The user explicitly prohibited subagents and new branches, so execute inline on the current branch.

**Goal:** Complete feature 002 T080-T082 with bounded shutdown, secure default HTTP export, validated configuration, extension-bean back-off, and a fully assembled Spring AI telemetry runtime.

**Architecture:** The framework-neutral core gains a single-worker `TelemetryRuntime` and an internal JDK HTTP transport. The Starter is the sole composition root: it validates and normalizes configuration, creates missing public extension beans, assembles queue/batching/retry/lifecycle components, and exposes ChatModel and Tool observation handlers.

**Tech Stack:** Java 21, Spring Boot 3.5.14, Spring AI 1.1.7, Micrometer, JDK `HttpClient`, JUnit 5, AssertJ, Maven Wrapper.

## Global Constraints

- Work on the current branch; do not create a branch or worktree.
- Do not use subagents.
- `springagentops.enabled=false` creates no listener, worker thread, queue, or network client.
- `springagentops.environment=production`, ignoring case, rejects non-loopback cleartext HTTP; other environments may use HTTP.
- Redirects are never followed, and the Project API Key is added only at the transport boundary.
- Validation errors contain only an approved error code and property name, never a configured value.
- Shutdown blocks for at most `springagentops.shutdown-timeout`, then counts and discards all queued, deferred, and in-flight spans.
- User `ContentRedactor`, `TraceTransport`, and `TelemetryIdGenerator` beans replace only their corresponding defaults.
- New HTTP, lifecycle, validation, and assembly types remain internal API; the promised auto-configuration class name does not change.

---

### Task 1: T080 bounded runtime lifecycle

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/ShutdownTimeoutIsBoundedTest.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/TelemetryRuntime.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/BoundedTelemetryQueue.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/QueueDropReason.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/TraceBatchAssembler.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/BatchExportWorker.java`

**Interfaces:**
- `TelemetryRuntime(BoundedTelemetryQueue queue, BatchExportWorker worker, Duration interval, Duration shutdownTimeout, Clock clock)`
- `void TelemetryRuntime.start()` starts one daemon thread named `springagentops-export`.
- `void TelemetryRuntime.close()` performs the idempotent bounded drain.
- `int BatchExportWorker.unexportedSpanCount()` reports the current batch plus assembler-deferred records.
- `int BoundedTelemetryQueue.discardForShutdown(int additionalCount)` atomically clears the queue, closes it, and increments the fixed `SHUTDOWN_TIMEOUT` counter once per unexported span.

- [x] **Step 1: Write lifecycle tests before production changes**

  Use real queue, assembler, worker, and serializer objects. Add one test whose recording transport accepts records and proves `close()` drains them. Add one transport that blocks in `send()` and prove `close()` returns within a generous upper bound around a 50 ms timeout, the queue reaches `CLOSED`, and `springagentops.queue.dropped{reason=SHUTDOWN_TIMEOUT}` equals queued + deferred + in-flight spans. Call `close()` twice and assert the counter and transport-call count do not change.

- [x] **Step 2: Verify RED**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am -Dtest=ShutdownTimeoutIsBoundedTest '-Dsurefire.failIfNoSpecifiedTests=false' test`

  Expected: test compilation fails because `TelemetryRuntime`, `SHUTDOWN_TIMEOUT`, and the unexported-count APIs do not exist.

- [x] **Step 3: Implement the minimal lifecycle**

  Add the signatures above. Track assembler-deferred and worker in-flight counts without record contents. `start()` transitions once to running. The worker drains available batches, waits only for the configured interval while running, and drains without an interval wait after shutdown begins. `close()` closes producer admission, wakes the worker, waits with a monotonic deadline, then counts/discards and interrupts the daemon worker at the deadline. Preserve the caller interrupt flag.

- [x] **Step 4: Verify GREEN and regressions**

  Run the focused command from Step 2, then:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am test`

  Expected: all core lifecycle, queue, batching, retry, and contract tests pass.

### Task 2: T082 secure HTTP transport and complete validation

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/HttpTraceTransportSecurityTest.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/HttpTraceTransport.java`
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/autoconfigure/StarterPropertiesValidationTest.java`
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/autoconfigure/SecretFreeDiagnosticsTest.java`
- Create: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/StarterConfigurationException.java`
- Create: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/StarterConfigurationValidator.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsProperties.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsAutoConfiguration.java`

**Interfaces:**
- `HttpTraceTransport(URI endpoint, String apiKey)` implements `TraceTransport` using `HttpClient.Redirect.NEVER`.
- It sends `Content-Type: application/json`, `X-SpringAgentOps-Api-Key`, `Idempotency-Key`, and optional `Content-Encoding` headers and returns only status plus a bounded parsed `Retry-After`.
- `StarterConfigurationValidator.validate(SpringAgentOpsProperties, Environment)` returns a package-private normalized configuration containing URI, secret, resource identity, limits, retry values, interval, GZIP flag, and shutdown timeout.

- [x] **Step 1: Write failing transport and validation tests**

  Use two local JDK HTTP servers to return a redirect from the first origin to the second. Assert only the first receives a request and the API Key never reaches the redirect target. Assert request headers and body are correct. With `ApplicationContextRunner`, cover every required property, API Key length, endpoint user-info, batch/queue/retry/interval/shutdown ranges, production remote HTTP rejection, production loopback HTTP acceptance, non-production HTTP acceptance, and service-name fallback from `spring.application.name`.

- [x] **Step 2: Verify RED**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-boot-starter -am -Dtest=HttpTraceTransportSecurityTest,StarterPropertiesValidationTest,SecretFreeDiagnosticsTest '-Dsurefire.failIfNoSpecifiedTests=false' test`

  Expected: compilation fails because the HTTP transport and validation types/properties are missing.

- [x] **Step 3: Implement secure transport and validator**

  Expand properties to the exact approved defaults: interval 5 s, GZIP true, batch 50/512, queue 8192/DROP_OLDEST, retry 3/500 ms/5 s/0.2, shutdown 2 s, and capture disabled. Parse endpoint text only inside the validator so binder failures cannot echo it. Store the API Key without a value-revealing `toString()`. Throw only `ST_CONFIG_REQUIRED`, `ST_CONFIG_RANGE`, or `ST_CONFIG_ENDPOINT` plus the property name. Build the JDK client without redirect, proxy, trust, or hostname-verification overrides.

- [x] **Step 4: Prove API Key non-disclosure and GREEN**

  Use a distinctive canary in valid and invalid enabled contexts. Traverse startup failure messages, bean string representations, meter IDs/tags, and transport exceptions; assert the canary is absent. Run the focused command from Step 2 and the complete core + Starter tests.

### Task 3: T081 extension back-off and full runtime assembly

**Files:**
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/autoconfigure/CustomBeansBackOffDefaultsTest.java`
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/autoconfigure/CompleteAutoConfigurationTest.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/pom.xml`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsAutoConfiguration.java`
- Modify: existing enabled Starter auto-configuration tests to supply the now-required safe base configuration.

**Interfaces:**
- Default beans: `ContentRedactor`, `TraceTransport`, `TelemetryIdGenerator`, and `Clock`, each conditional where appropriate.
- Internal beans: validated configuration, queue, serializer, resource, limits, assembler, retry policy, worker, `TelemetryRuntime`, `ObservationContentMapper`, `ChatModelObservationHandler`, and `ToolCallingObservationHandler`.
- `TelemetryRuntime` bean uses `initMethod="start"` and `destroyMethod="close"`.

- [x] **Step 1: Write failing back-off and assembly tests**

  First assert an enabled valid context has one default bean for each public extension. Then supply custom redactor, transport, and ID generator independently and together; assert identity equality and a single bean of each type. Assert one queue, worker, runtime, ChatModel handler, and Tool handler exist. Enqueue a real completed record and use a latch-based custom transport to prove the auto-started runtime exports a schema-shaped payload with the custom idempotency key.

- [x] **Step 2: Verify RED**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-boot-starter -am -Dtest=CustomBeansBackOffDefaultsTest,CompleteAutoConfigurationTest '-Dsurefire.failIfNoSpecifiedTests=false' test`

  Expected: assertions fail because transport, ID generator, lifecycle, batching, and observation-handler beans are not assembled.

- [x] **Step 3: Complete the composition root**

  Add the Spring AI adapter module as a Starter dependency. Use `@ConditionalOnMissingBean` only for replaceable extension defaults. Build internal objects from normalized configuration and use an optional application `MeterRegistry` and `Tracer`, falling back to no-op behavior. Configure content mapping as disabled unless capture is explicitly enabled. Keep every bean method package-private and retain the existing public top-level auto-configuration class as the only public Starter type.

- [x] **Step 4: Verify GREEN and disabled zero side effects**

  Run the focused command from Step 2, then all Starter tests. Re-run `DisabledStarterHasZeroSideEffectsTest` and assert the disabled context still contains no runtime, worker, queue, handler, or transport bean.

### Task 4: Metadata, traceability, and complete verification

**Files:**
- Modify: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/contract/ConfigurationMetadataTest.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/resources/META-INF/additional-spring-configuration-metadata.json`
- Modify: `specs/002-spring-boot-starter/tasks.md`
- Modify: `specs/002-spring-boot-starter/traceability.md`

- [x] **Step 1: Extend the metadata contract test before metadata changes**

  Assert every property from `contracts/configuration.md` appears with a nonblank description and correct type/default where applicable. Assert generated metadata and hints contain property names only and do not contain the API Key canary.

- [x] **Step 2: Verify RED, then complete metadata**

  Run `ConfigurationMetadataTest` alone and observe missing-property failures. Add JavaDoc to every property getter/field and retain explicit enum hints. Re-run until it passes.

- [x] **Step 3: Update task evidence**

  Mark T080, T081, and T082 complete. Update traceability to name `ShutdownTimeoutIsBoundedTest`, `CustomBeansBackOffDefaultsTest`, `StarterPropertiesValidationTest`, `HttpTraceTransportSecurityTest`, and `SecretFreeDiagnosticsTest` as implemented evidence.

- [x] **Step 4: Run full verification**

  Run:
  `./mvnw.cmd --batch-mode --no-transfer-progress test`

  Then run `git diff --check`, inspect `git status --short`, and inspect `git diff --stat`. Expected: the Maven reactor exits 0, no test fails, no whitespace error is reported, no generated build output is tracked, and changes are limited to this plan, T080-T082 implementation/tests, metadata, and traceability.

- [x] **Step 5: Commit the completed slice**

  Stage only the files in this plan and commit with `Complete starter lifecycle and auto-configuration`.
