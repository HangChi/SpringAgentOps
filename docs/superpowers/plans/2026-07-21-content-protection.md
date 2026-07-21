# Content Protection Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete T040-T043 with default-disabled content capture, queue-before redaction, structured fail-closed rules, and bounded startup/runtime behavior.

**Architecture:** Core owns immutable framework-neutral content values and a precompiled default redactor. The Spring AI adapter uses lazy content suppliers so disabled capture never reads sensitive accessors, while Starter configuration constructs and validates the default redactor at context startup.

**Tech Stack:** Java 21, Maven Wrapper 3.9.11, Spring Boot 3.5.14, Spring AI 1.1.7, Micrometer, Jackson, JUnit 5, AssertJ.

## Global Constraints

- Do not use subagents.
- Work inline in the current repository as already authorized by the user.
- Core must not reference Spring AI or Spring Boot types.
- Content capture defaults to disabled and must not invoke a content supplier.
- The replacement is exactly `[REDACTED]`; matched text must not survive in records, payloads, errors, logs, or metric tags.
- A captured value must serialize to at most 65,536 UTF-8 bytes.
- Each rule list has at most 128 items and each rule has at most 1,024 characters.
- Runtime extraction, parsing, redaction, and limit failures become `NOT_CAPTURED`; invalid configured rules fail startup with `ST_CONFIG_REDACTION_RULE` and a property name only.
- T050-T052 own the real bounded queue; `CompletedSpanSink` is the queue-entry seam in this plan.

---

### Task 1: T040 Content Protection RED

**Files:**
- Create: `sdk/spring-agentops-spring-ai/src/test/java/io/springagentops/springai/contract/ContentRedactedBeforeQueueTest.java`

**Interfaces:**
- Consumes: real ChatModel/Tool Calling Observations and `CompletedSpanSink`.
- Produces: wished APIs `ContentCandidate`, `ContentRedactor`, `RedactionResult`, `RedactionRules`, `DefaultContentRedactor`, and `ObservationContentMapper`.

- [x] **Step 1: Write the disabled-capture tests**

Import the wished APIs and assert that `ObservationContentMapper.disabled()`
maps a supplier that throws `AssertionError` without invoking it. Run real
ChatModel and Tool Observations through their existing three-argument handlers
and assert both contents are `NOT_CAPTURED` with no value.

- [x] **Step 2: Write the enabled queue-before-redaction test**

Construct:

```java
ContentRedactor redactor = new DefaultContentRedactor(new RedactionRules(
        List.of("password"), List.of(), List.of(), List.of(),
        List.of("Bearer\\s+[A-Za-z0-9._-]+")));
ObservationContentMapper mapper = ObservationContentMapper.enabled(redactor);
```

Run real ChatModel and Tool Observations containing distinct fixed-field and
regex canaries. The collecting sink must receive `CAPTURED` values containing
`[REDACTED]`; scan records, schema-valid serialized payloads, captured process
output, and Micrometer meter identifiers/tags to prove raw canaries are absent.

- [x] **Step 3: Verify RED**

Run:

```powershell
.\mvnw.cmd -pl sdk/spring-agentops-spring-ai -am '-Dtest=ContentRedactedBeforeQueueTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: test compilation fails only because the wished content API and
`ObservationContentMapper` do not exist. Do not change production code before
recording this failure.

### Task 2: T041 Minimal Content Model and Fixed/Regex Redaction

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/ContentCandidate.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/ContentRedactor.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/RedactionResult.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/CaptureContent.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/RedactionRules.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/DefaultContentRedactor.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/CompletedSpanRecord.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/TraceBatchJsonSerializer.java`
- Create: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ObservationContentMapper.java`
- Modify: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ChatModelObservationHandler.java`
- Modify: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ToolCallingObservationHandler.java`
- Modify: existing core and Spring AI tests that construct or inspect `CompletedSpanRecord`.

**Interfaces:**
- `ContentCandidate(Source, Format, mediaType, value)` is immutable and rejects nulls.
- `RedactionResult` permits only `Captured(mediaType, value)` and `NotCaptured(Reason)`.
- `CaptureContent.notCaptured(reason)` and `CaptureContent.captured(mediaType, value)` enforce 001 state/value invariants.
- Existing handler constructors delegate to `ObservationContentMapper.disabled()`; overloads accept a mapper.

```java
public record ContentCandidate(Source source, Format format, String mediaType, String value) {
    public enum Source { MODEL_INPUT, MODEL_OUTPUT, TOOL_ARGUMENTS, TOOL_RESULT }
    public enum Format { TEXT, JSON, HTTP_HEADERS, URI }
}

public interface ContentRedactor {
    RedactionResult redact(ContentCandidate candidate);
}

public sealed interface RedactionResult {
    record Captured(String mediaType, String value) implements RedactionResult {}
    record NotCaptured(Reason reason) implements RedactionResult {}
    enum Reason {
        DISABLED, SOURCE_UNAVAILABLE, REDACTION_FAILED,
        LIMIT_EXCEEDED, UNSUPPORTED_TYPE
    }
}

public record RedactionRules(
        List<String> fixedFieldNames,
        List<String> jsonPaths,
        List<String> headerNames,
        List<String> queryParameterNames,
        List<String> regex) {
}

public final class ObservationContentMapper {
    public static ObservationContentMapper disabled();
    public static ObservationContentMapper enabled(ContentRedactor redactor);
    public CaptureContent map(Supplier<ContentCandidate> candidateSupplier);
}
```

- [x] **Step 1: Implement immutable content values**

Add `ContentCandidate` with nested `Source` and `Format` enums, the approved
`ContentRedactor` method, and sealed `RedactionResult` records. A
`NotCaptured` result stores only its reason; a `Captured` result requires a
nonblank media type and non-null value.

- [x] **Step 2: Replace string states in the internal record**

Change `CompletedSpanRecord` input/output fields from `String` to
`CaptureContent`. Update serializer content mapping to emit:

```json
{"state":"NOT_CAPTURED"}
```

or:

```json
{"state":"CAPTURED","mediaType":"text/plain","value":"safe"}
```

Never serialize the local not-captured reason.

- [x] **Step 3: Implement the minimal default redactor**

`RedactionRules` defensively copies five rule lists. For T041,
`DefaultContentRedactor` recursively redacts case-insensitive JSON field names,
then applies precompiled regex replacements to textual values. JSON parse or
processing failures return `NotCaptured(REDACTION_FAILED)`.

- [x] **Step 4: Implement lazy adapter mapping**

`ObservationContentMapper.disabled()` returns `NotCaptured(DISABLED)` without
calling its supplier. `enabled(redactor)` catches nonfatal mapper/redactor
failures, validates the returned result, checks serialized value size, and
maps it to `CaptureContent`.

ChatModel supplies newline-joined request/response text as `TEXT/text/plain`.
Tool Calling supplies arguments as `JSON/application/json` and result as JSON
when syntactically JSON, otherwise `TEXT/text/plain`. Missing response/result
becomes `SOURCE_UNAVAILABLE`.

- [x] **Step 5: Verify GREEN**

Run the focused T040 command. Expected: all selected tests pass, both payload
forms validate against 001, and no canary appears.

### Task 3: T042 Structured Rules and Fail-Closed Behavior

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/StructuredContentRedactionTest.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/CompiledJsonPath.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/DefaultContentRedactor.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/RedactionRules.java`
- Modify: `sdk/spring-agentops-spring-ai/src/test/java/io/springagentops/springai/contract/ContentRedactedBeforeQueueTest.java`

**Interfaces:**
- JSON Path accepts `$`, dot/bracket properties, numeric indexes, and `[*]`.
- Header and query matching is case-insensitive and format-specific.
- Every malformed runtime candidate or throwing custom redactor maps to `NOT_CAPTURED` without its message.

```java
final class CompiledJsonPath {
    static CompiledJsonPath compile(String expression);
    void redact(JsonNode root, String replacement);
}
```

- [x] **Step 1: JSON Path RED then GREEN**

Test `$.users[*].credential` against nested arrays, observe the raw credential
survive, then add `CompiledJsonPath` parsing/traversal and verify replacement.

- [x] **Step 2: Header-name RED then GREEN**

Test an `HTTP_HEADERS` candidate containing mixed-case `Authorization` and
`Cookie` fields, observe leakage, then replace only matching field values while
preserving non-sensitive headers.

- [x] **Step 3: Query-parameter RED then GREEN**

Test a `URI` candidate with mixed-case configured parameter names and a
fragment, observe leakage, then replace matching raw query values while
preserving path, unrelated parameters, and fragment.

- [x] **Step 4: Malformed-input RED then GREEN**

Add separate malformed JSON, header, and URI cases. Each must return
`NotCaptured(REDACTION_FAILED)`, and `result.toString()` must not contain the
candidate canary. Implement strict parsers and safe result construction.

- [x] **Step 5: Throwing-redactor RED then GREEN**

Use `ObservationContentMapper.enabled(candidate -> { throw new
IllegalStateException("secret-canary"); })`. Assert `NOT_CAPTURED`, reason
`REDACTION_FAILED`, and no exception escape. Add only the boundary handling
needed for the test.

- [x] **Step 6: Run the focused core and adapter tests**

Run:

```powershell
.\mvnw.cmd -pl sdk/spring-agentops-spring-ai -am '-Dtest=StructuredContentRedactionTest,ContentRedactedBeforeQueueTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: all T040-T042 tests pass with no failures.

### Task 4: T043 Startup Compilation, Limits, and Refactor

**Files:**
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/ContentRedactionLimitsTest.java`
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/autoconfigure/ContentRedactorAutoConfigurationTest.java`
- Create: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/RedactionConfigurationException.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/RedactionRules.java`
- Modify: `sdk/spring-agentops-sdk-core/src/main/java/io/springagentops/sdk/internal/DefaultContentRedactor.java`
- Modify: `sdk/spring-agentops-spring-ai/src/main/java/io/springagentops/springai/observation/ObservationContentMapper.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/pom.xml`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsProperties.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsAutoConfiguration.java`
- Modify: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/contract/ConfigurationMetadataTest.java`
- Modify: `specs/002-spring-boot-starter/tasks.md`

**Interfaces:**
- `RedactionConfigurationException` exposes safe code `ST_CONFIG_REDACTION_RULE` and property name; its message contains no configured value.
- Starter creates a default `ContentRedactor` only when enabled and no custom redactor exists.

```java
public final class RedactionConfigurationException extends IllegalArgumentException {
    public String code();
    public String propertyName();
}

@Bean
@ConditionalOnMissingBean(ContentRedactor.class)
ContentRedactor contentRedactor(SpringAgentOpsProperties properties) {
    return new DefaultContentRedactor(properties.getCapture().toRules());
}
```

- [x] **Step 1: Configuration-limit RED then GREEN**

Test 129 rules, a 1,025-character rule, malformed JSON Path, regex
backreference/lookaround/nested quantifier, and JSON nesting over 64. Runtime
nesting yields `LIMIT_EXCEEDED`; configured-rule failures throw the safe
configuration exception. Add eager validation/compilation to constructors.

- [x] **Step 2: Content-size RED then GREEN**

Test a captured string whose Jackson UTF-8 serialized value exceeds 65,536
bytes. It must become `NOT_CAPTURED/LIMIT_EXCEEDED`; a nearby valid value stays
captured. Enforce the exact byte limit in `ObservationContentMapper`.

- [x] **Step 3: Performance-smoke RED then GREEN**

Use `assertTimeout(Duration.ofSeconds(1), ...)` for 100 redactions of a valid
near-limit value with precompiled rules. If it fails, remove repeated parsing or
compilation from the per-candidate path without weakening checks.

- [x] **Step 4: Starter startup RED then GREEN**

With `ApplicationContextRunner`, assert enabled configuration creates one
default redactor, a user redactor causes back-off, and an invalid regex fails
startup with a message containing only `ST_CONFIG_REDACTION_RULE` and
`springagentops.capture.redaction.regex`. Add the core dependency, nested
properties, and conditional bean.

- [x] **Step 5: Metadata RED then GREEN**

Extend `ConfigurationMetadataTest` to require
`springagentops.capture.content=false` and all five rule-list keys with nonblank
descriptions. Add Javadocs on nested property accessors until generated
metadata satisfies the assertions.

- [x] **Step 6: Refactor and mark tasks complete**

Remove duplicated content conversion and rule validation helpers, retain the
old handler constructors, then change only T040-T043 checkboxes to `[x]`.

- [x] **Step 7: Full verification**

Run the Maven reactor, isolated Python contract unit test, complete contract
validator, `git diff --check`, and core framework-boundary import scan. Expected
results: zero failures; T040-T043 are the only new implementation slice.
