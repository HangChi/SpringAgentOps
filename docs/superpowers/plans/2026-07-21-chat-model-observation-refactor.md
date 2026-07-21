# ChatModel Observation Optional Metadata Refactor Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete T022 by omitting absent optional ChatModel metadata and enforcing a Spring-AI-free core API boundary.

**Architecture:** The Spring AI adapter normalizes only meaningful values returned by public accessors and never passes null or blank optional attributes into core. Core retains immutable, framework-neutral records and serialization.

**Tech Stack:** Java 21, Maven Wrapper 3.9.11, Spring AI 1.1.7, Micrometer Observation, JUnit 5, AssertJ, NetworkNT JSON Schema Validator.

## Global Constraints

- Do not use subagents.
- `spring-agentops-sdk-core` must not depend on or expose Spring AI types.
- Do not use reflection to recover optional Spring AI metadata.
- Content remains `NOT_CAPTURED` and must not enter attributes.
- Tool mapping, error mapping, failure isolation, streaming, and trace context remain out of scope.

---

### Task 1: Missing Optional ChatModel Metadata

**Files:**
- Modify: `sdk/spring-agentops-spring-ai/src/test/java/io/springagentops/springai/contract/CompletedChatModelObservationProducesModelSpanTest.java`
- Modify: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ChatModelObservationHandler.java`

**Interfaces:**
- Consumes: `ChatResponseMetadata.getModel()` and `getUsage()` public accessors.
- Produces: a `CompletedSpanRecord` whose attribute map contains no null values.

- [ ] **Step 1: Write the failing integration test**

Add a real Observation lifecycle test whose response model is absent and whose
public `Usage` accessors return absent individual token values. Serialize the
emitted record and assert the 001 Schema accepts it, required MODEL attributes
remain, and response/token attributes are absent.

- [ ] **Step 2: Run the focused test to verify RED**

Run:

```powershell
.\mvnw.cmd --settings C:\tmp\springagentops-maven-central-settings.xml --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-ai -am -Dtest=CompletedChatModelObservationProducesModelSpanTest '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: the new test fails because Spring AI represents the absent response
model as an empty string and the adapter exports it instead of omitting it.

- [ ] **Step 3: Implement the minimal null-safe mapping**

Add the response model only when it is non-null and non-blank, and guard a
missing response metadata object before reading its accessors. Keep usage token
mapping through `putIfPresent` and do not export total tokens.

- [ ] **Step 4: Run the focused test to verify GREEN**

Run the command from Step 2. Expected: both ChatModel contract tests pass.

### Task 2: Framework-Neutral Core Boundary

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/CoreBoundaryIsFrameworkNeutralTest.java`

**Interfaces:**
- Consumes: the five public cross-module core boundary types.
- Produces: a regression guard against `org.springframework.ai` in public type signatures.

- [ ] **Step 1: Add the boundary contract test**

Reflect over constructors, methods, return/parameter types, and record
components of `TelemetryIdGenerator`, `CompletedSpanRecord`,
`CompletedSpanSink`, `ResourceIdentity`, and `TraceBatchJsonSerializer`.
Assert that no observed type name starts with `org.springframework.ai`.

- [ ] **Step 2: Run the core tests**

Run:

```powershell
.\mvnw.cmd --settings C:\tmp\springagentops-maven-central-settings.xml --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am test
```

Expected: the existing 18 schema tests and the new boundary test pass.

### Task 3: Completion Evidence

**Files:**
- Modify: `specs/002-spring-boot-starter/tasks.md`

- [ ] **Step 1: Mark T022 complete**

Change only the T022 checkbox from `[ ]` to `[x]`.

- [ ] **Step 2: Run all verification**

Run the full Maven reactor, the Python contract regression, contract
validation, `git diff --check`, and a source import scan of core main code.
Expected: all commands exit zero and core main has no Spring AI imports.

- [ ] **Step 3: Review the final diff**

Confirm only T022 tests, the minimal handler refactor, task status, and these
design/plan records changed. Do not commit unless the user requests it.
