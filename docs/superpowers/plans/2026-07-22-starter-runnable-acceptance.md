# Starter Runnable Acceptance Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete T090–T093 with one Maven Wrapper command that runs the Spring AI compatibility matrix, synchronous-path performance and blocking probes, HTTP-stub Quick Start scenarios, and the full repository test suite.

**Architecture:** Keep acceptance code in the existing Starter test source set and activate it only through a `starter-acceptance` Maven profile backed by Failsafe. Compatibility uses bounded nested Maven Wrapper builds for the manifest-pinned versions; performance and HTTP acceptance exercise the real handlers, runtime, auto-configuration, and JDK HTTP stack without adding production API.

**Tech Stack:** Java 21, Maven Wrapper 3.9.11, Maven Surefire/Failsafe, Spring Boot 3.5.14, Spring AI 1.1.0 and 1.1.7, Micrometer Observation, JDK `HttpServer`, Jackson, JUnit 5, AssertJ, GitHub Actions.

## Global Constraints

- Work on the current `main` branch; do not create a branch or worktree.
- Do not use subagents; execute this plan inline with checkpoints.
- Java release is 21; Spring Boot range is `[3.5.0,3.6.0)`; Spring AI range is `[1.1.0,1.2.0)`.
- Runtime matrix versions are exactly `1.1.0` and `1.1.7`, sourced from `compatibility-matrix.json`.
- Incremental synchronous overhead must satisfy P95 ≤ 1 ms and P99 ≤ 5 ms.
- The business thread must not call or wait for transport, compression, retry sleep, disk I/O, or worker completion.
- Acceptance must use only loopback HTTP and fake canaries; diagnostics must never print API keys or payload content.
- Do not change published APIs or add a published Maven module.
- Every production behavior change, if one becomes necessary, starts with a failing public-behavior test.

---

### Task 1: Acceptance Profile Contract

**Files:**
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/StarterAcceptanceProfileContractTest.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/pom.xml`

**Interfaces:**
- Consumes: `specs/002-spring-boot-starter/contracts/compatibility-matrix.json` with `springAi.ci` equal to `["1.1.0", "1.1.7"]`.
- Produces: Maven profile `starter-acceptance`, Failsafe include `**/*AcceptanceIT.java`, and test system property `springagentops.repository-root`.

- [x] **Step 1: Write the failing POM contract test**

Create a JUnit test that parses the module POM with namespace-aware DOM and asserts:

```java
assertThat(xpath.evaluate(
        "count(/m:project/m:profiles/m:profile[m:id='starter-acceptance'])",
        document)).isEqualTo("1");
assertThat(xpath.evaluate(
        "string(/m:project/m:profiles/m:profile[m:id='starter-acceptance']"
                + "/m:build/m:plugins/m:plugin[m:artifactId='maven-failsafe-plugin']"
                + "/m:configuration/m:includes/m:include)",
        document)).isEqualTo("**/*AcceptanceIT.java");
```

It also loads the compatibility manifest with Jackson and asserts the exact two matrix values.

- [x] **Step 2: Run the contract test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-boot-starter -am -Dtest=StarterAcceptanceProfileContractTest '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: FAIL because profile `starter-acceptance` does not exist.

- [x] **Step 3: Add the minimal Maven profile**

Add the compatibility manifest as a Starter test resource. Add a profile containing `maven-failsafe-plugin` with goals `integration-test` and `verify`, include only `**/*AcceptanceIT.java`, and pass:

```xml
<systemPropertyVariables>
  <springagentops.repository-root>${maven.multiModuleProjectDirectory}</springagentops.repository-root>
</systemPropertyVariables>
```

- [x] **Step 4: Run the contract test and verify GREEN**

Run the Step 2 command. Expected: `StarterAcceptanceProfileContractTest` PASS.

- [x] **Step 5: Commit the profile contract**

```powershell
git add -- sdk/spring-agentops-spring-boot-starter/pom.xml sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/StarterAcceptanceProfileContractTest.java
git commit -m "Add starter acceptance profile"
```

---

### Task 2: Spring AI Compatibility Matrix

**Files:**
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/SpringAiCompatibilityAcceptanceIT.java`
- Create after RED: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/MavenWrapperMatrix.java`
- Create: `.github/workflows/starter.yml`

**Interfaces:**
- Consumes: repository root system property and manifest `springAi.ci` versions.
- Produces: `MavenWrapperMatrix.run(List<String> versions)`; each version executes the full reactor `test` goal with `-Dspring-ai.version=<version>` and a finite timeout.

- [x] **Step 1: Write the failing compatibility acceptance test**

```java
@Test
void supportedSpringAiPatchesBuildAndPassTheFullTestSuite() throws Exception {
    List<String> versions = manifestVersions();
    assertThat(versions).containsExactly("1.1.0", "1.1.7");
    assertThat(MavenWrapperMatrix.fromRepositoryRoot().run(versions))
            .allSatisfy(result -> assertThat(result.exitCode()).isZero());
}
```

- [x] **Step 2: Compile acceptance tests and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-boot-starter -am -Pstarter-acceptance -Dit.test=SpringAiCompatibilityAcceptanceIT verify
```

Expected: test compilation FAIL because `MavenWrapperMatrix` is missing.

- [x] **Step 3: Implement the bounded wrapper runner**

Implement a test-support class that:

- chooses `cmd.exe /d /c mvnw.cmd` on Windows and `./mvnw` elsewhere;
- appends `--batch-mode --no-transfer-progress -Dspring-ai.version=<version> test`;
- starts in the repository root without forwarding the acceptance profile;
- drains merged stdout/stderr concurrently;
- enforces a five-minute timeout per version and terminates a timed-out child;
- returns immutable results containing only version, exit code, timeout flag, elapsed duration, and bounded output;
- throws/asserts using the version plus the last safe output section.

- [x] **Step 4: Verify both compatibility cells GREEN**

Run the Step 2 command. Expected: nested Maven reactors PASS for Spring AI `1.1.0` and `1.1.7`.

- [x] **Step 5: Add the CI matrix**

Create `starter.yml` with Java 21 and two jobs:

```yaml
strategy:
  matrix:
    spring-ai: ["1.1.0", "1.1.7"]
```

The matrix runs `./mvnw --batch-mode --no-transfer-progress -Dspring-ai.version=${{ matrix.spring-ai }} test`. A separate current-patch job runs `./mvnw --batch-mode --no-transfer-progress -Pstarter-acceptance verify`.

- [x] **Step 6: Commit compatibility acceptance**

```powershell
git add -- .github/workflows/starter.yml sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/MavenWrapperMatrix.java sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/SpringAiCompatibilityAcceptanceIT.java
git commit -m "Verify Spring AI compatibility matrix"
```

---

### Task 3: Synchronous Performance and Blocking Probe

**Files:**
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/SynchronousPathPerformanceAcceptanceIT.java`
- Create after RED: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/SynchronousPathProbe.java`

**Interfaces:**
- Consumes: real `ChatModelObservationHandler`, `BoundedTelemetryQueue`, `TelemetryRuntime`, and a deliberately blocking `TraceTransport`.
- Produces: `SynchronousPathProbe.Measurement(sampleCount, p95Nanos, p99Nanos)` and safe summary text.

- [x] **Step 1: Write the failing acceptance tests**

Add two tests:

```java
@Test
void incrementalObservationOverheadStaysWithinBudget() {
    Measurement result = SynchronousPathProbe.measure(2_000, 10_000);
    assertThat(result.p95Nanos()).isLessThanOrEqualTo(1_000_000L);
    assertThat(result.p99Nanos()).isLessThanOrEqualTo(5_000_000L);
}

@Test
void blockedTransportNeverBlocksTheBusinessThread() {
    BlockingResult result = SynchronousPathProbe.probeBlockedTransport();
    assertThat(result.businessCompletedWithinBudget()).isTrue();
    assertThat(result.transportThread()).startsWith("springagentops-export");
    assertThat(result.transportThread()).isNotEqualTo(result.businessThread());
}
```

- [x] **Step 2: Compile and verify RED**

Run the acceptance command limited to `SynchronousPathPerformanceAcceptanceIT`. Expected: compilation FAIL because `SynchronousPathProbe` is missing.

- [x] **Step 3: Implement measurement and blocking support**

Use fixed observation inputs and content-disabled handlers. Warm up baseline and instrumented registries, record paired durations, clamp each incremental value to zero, sort, and use nearest-rank percentiles. For the blocking test, start a real runtime with a transport held by a latch, wait until its worker enters transport, then complete a second Observation on executor `acceptance-business` and require it to finish within 250 ms before releasing transport.

- [x] **Step 4: Verify GREEN and repeatability**

Run the focused acceptance test twice. Expected both runs: P95 ≤ 1,000 µs, P99 ≤ 5,000 µs, business callback completes while transport remains blocked, transport caller is `springagentops-export`.

- [x] **Step 5: Commit the probes**

```powershell
git add -- sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/SynchronousPathPerformanceAcceptanceIT.java sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/SynchronousPathProbe.java
git commit -m "Add synchronous path acceptance probes"
```

---

### Task 4: HTTP Stub Quick Start Acceptance

**Files:**
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/QuickStartHttpStubAcceptanceIT.java`
- Create after RED: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/QuickStartHttpStub.java`

**Interfaces:**
- Consumes: actual `SpringAgentOpsAutoConfiguration`, auto-configured MODEL/TOOL handlers, JDK `HttpTraceTransport`, and loopback `HttpServer`.
- Produces: finite-wait recorded requests exposing decoded JSON, content encoding, API-key header presence, idempotency key, and request thread.

- [x] **Step 1: Write three failing Quick Start scenarios**

Add tests for:

- completed ChatModel → one HTTP request with MODEL/OK, model, token, and valid 001 structure;
- failed Tool → same business exception instance plus TOOL/ERROR HTTP payload;
- default capture → canary prompt/completion/arguments/result absent and every exported input/output state `NOT_CAPTURED`.

The tests boot the actual auto-configuration with loopback endpoint, fake 16+ character API key, `development`, service name, `100ms` interval, finite shutdown timeout, and default GZIP.

- [x] **Step 2: Compile and verify RED**

Run the focused acceptance test. Expected: compilation FAIL because `QuickStartHttpStub` is missing.

- [x] **Step 3: Implement the HTTP stub harness**

Use `HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)`, record requests into a blocking queue, decode GZIP when declared, respond 202, and close the exchange. Provide a three-second `awaitRequest()` deadline and `AutoCloseable.close()` that stops the server and executor.

- [x] **Step 4: Verify all three scenarios GREEN**

Run the focused acceptance test. Expected: all three scenarios PASS with requests generated by the real worker and transport.

- [x] **Step 5: Commit Quick Start acceptance**

```powershell
git add -- sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/QuickStartHttpStub.java sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/acceptance/QuickStartHttpStubAcceptanceIT.java
git commit -m "Verify Quick Start with HTTP stub"
```

---

### Task 5: Merge Ready Evidence and Full Verification

**Files:**
- Modify: `specs/002-spring-boot-starter/tasks.md`
- Modify: `specs/002-spring-boot-starter/traceability.md`
- Modify: `specs/002-spring-boot-starter/quickstart.md`
- Create: `specs/002-spring-boot-starter/checklists/merge-ready.md`
- Create: `specs/002-spring-boot-starter/compatibility.md`
- Modify: `docs/superpowers/plans/2026-07-22-starter-runnable-acceptance.md`

**Interfaces:**
- Consumes: actual command outputs from Tasks 1–4.
- Produces: final T090–T093 evidence, release compatibility statement, and one documented acceptance command.

- [x] **Step 1: Run the single acceptance entry point**

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -Pstarter-acceptance verify
```

Expected: all ordinary tests, three acceptance IT classes, and both nested compatibility builds PASS.

- [x] **Step 2: Run contract validation**

```powershell
python tools/contract-validation/validate_contracts.py
```

Expected: Starter contracts and Markdown links PASS. If the managed environment lacks validator dependencies, install only the pinned `tools/contract-validation/requirements.txt` dependencies after approval, then rerun.

- [x] **Step 3: Update evidence documents**

Mark T090–T093 complete with exact class/command evidence. Set traceability to Merge Ready, add the measured P95/P99 values from the successful run, state the tested compatibility versions, document the single command and expected signals, and record all Merge Ready checklist items truthfully.

- [x] **Step 4: Re-run verification after documentation changes**

Run contract validation and `-Pstarter-acceptance verify` again. Expected: both PASS with no secret canary in logs.

- [x] **Step 5: Review the complete diff**

```powershell
git diff --check
git status --short
git diff --stat
```

Confirm there are no placeholders, generated artifacts, secrets, unrelated edits, branch changes, or public API changes.

- [x] **Step 6: Commit final evidence**

```powershell
git add -- specs/002-spring-boot-starter/tasks.md specs/002-spring-boot-starter/traceability.md specs/002-spring-boot-starter/quickstart.md specs/002-spring-boot-starter/checklists/merge-ready.md specs/002-spring-boot-starter/compatibility.md docs/superpowers/plans/2026-07-22-starter-runnable-acceptance.md
git commit -m "Complete runnable starter acceptance"
```

## Self-Review

- Spec coverage: T090 maps to Task 2, T091 to Task 3, T092 to Task 4, and T093 to Task 5; Task 1 supplies the common command gate.
- Placeholder scan: no unfinished markers or deferred implementation remains.
- Type consistency: acceptance class suffix, Maven include, helper names, manifest versions, and command profile all match across tasks.
- Scope: all changes are test/build/CI/documentation unless a failing acceptance test proves a production correction is required.

## Execution Choice

The user explicitly selected inline execution and prohibited subagents. Use `superpowers:executing-plans` in this session and execute Tasks 1–5 in order.
