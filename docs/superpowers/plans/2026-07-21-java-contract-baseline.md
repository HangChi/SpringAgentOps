# Java Contract Baseline Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Execute feature-002 T003 and T012 by validating the approved 001 JSON Schema fixtures in Java and locking the current Starter public auto-configuration surface.

**Architecture:** Keep all schema validation dependencies and fixture mutation code under `src/test`; source the contract artifacts directly from `specs` through Maven test resources. Add a separate Starter reflection test that compares compiled public top-level types with the implemented portion of the approved API snapshot.

**Tech Stack:** Java 21, Maven Wrapper 3.9.11, JUnit 5, AssertJ, Jackson 2, NetworkNT JSON Schema Validator 2.0.4, Spring Boot 3.5.14.

## Global Constraints

- Java release is 21; Spring Boot support line is 3.5.x; Spring AI support line is 1.1.x.
- Build entry point is Maven Wrapper and the version is `0.0.1-SNAPSHOT`.
- `trace.schema.json` remains the only source of truth for JSON Schema behavior.
- Java tests cover the canonical valid fixture, all `positiveCases`, and all `schemaCases`; `semanticCases` remain exclusively in the Python contract suite.
- JSON Schema and Jackson dependencies are test scope only and must not enter the core runtime dependency graph.
- Format assertions are enabled explicitly for Draft 2020-12.
- The only currently implemented promised Starter public type is `io.springagentops.starter.autoconfigure.SpringAgentOpsAutoConfiguration`.
- No MODEL/TOOL mapping, serializer, DTO generation, queue, transport, content capture, retry, or configuration property implementation is part of this batch.
- No production code may be written before its failing test is observed.
- Work directly in the current checkout; do not create a worktree or branch and do not use subagents.

---

### Task 1: Java Schema Fixture Compatibility

**Files:**
- Modify: `pom.xml`
- Modify: `sdk/spring-agentops-sdk-core/pom.xml`
- Modify: `specs/001-trace-event-contract/contracts/test-vectors.json`
- Modify: `tools/contract-validation/validate_contracts.py`
- Create: `tools/contract-validation/test_validate_contracts.py`
- Create: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/TracePayloadSchemaCompatibilityTest.java`
- Create after RED: `sdk/spring-agentops-sdk-core/src/test/java/io/springagentops/sdk/contract/TraceContractFixtures.java`

**Interfaces:**
- Consumes: `contracts/001/trace.schema.json`, `contracts/001/test-vectors.json`, and `contracts/001/examples/valid-trace-batch.json` from the test classpath.
- Produces: package-private `TraceContractFixtures` with `load()`, `canonicalFixture()`, `positiveCases()`, `schemaCases()`, `payloadFor(ContractCase)`, and `validate(JsonNode)` for later core contract tests.

- [x] **Step 1: Add test-only dependency and resource wiring**

Add this property to the root `pom.xml` properties:

```xml
<json-schema-validator.version>2.0.4</json-schema-validator.version>
```

Add these sections to `sdk/spring-agentops-sdk-core/pom.xml` after `artifactId`:

```xml
<dependencies>
    <dependency>
        <groupId>com.networknt</groupId>
        <artifactId>json-schema-validator</artifactId>
        <version>${json-schema-validator.version}</version>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.junit.jupiter</groupId>
        <artifactId>junit-jupiter</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.assertj</groupId>
        <artifactId>assertj-core</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.slf4j</groupId>
        <artifactId>slf4j-nop</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>

<build>
    <testResources>
        <testResource>
            <directory>${maven.multiModuleProjectDirectory}/specs/001-trace-event-contract/contracts</directory>
            <targetPath>contracts/001</targetPath>
            <includes>
                <include>trace.schema.json</include>
                <include>test-vectors.json</include>
                <include>examples/valid-trace-batch.json</include>
            </includes>
        </testResource>
    </testResources>
</build>
```

- [x] **Step 2: Verify the test harness resolves without production dependencies**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am test
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core dependency:tree -Dscope=compile
```

Expected: `BUILD SUCCESS`, zero core tests, and no compile-scope dependency below `spring-agentops-sdk-core`.

- [x] **Step 3: Write the failing public-behavior contract test**

Create `TracePayloadSchemaCompatibilityTest.java`:

```java
package io.springagentops.sdk.contract;

import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

final class TracePayloadSchemaCompatibilityTest {

    private final TraceContractFixtures fixtures = TraceContractFixtures.load();

    @Test
    void canonicalFixtureMatchesTheTraceBatchSchema() {
        assertThat(fixtures.validate(fixtures.canonicalFixture()))
                .as("canonical valid TraceBatch fixture")
                .isEmpty();
    }

    @TestFactory
    Stream<DynamicTest> acceptsEveryPositiveSchemaVector() {
        return fixtures.positiveCases().stream()
                .map(testCase -> dynamicTest(testCase.name(), () ->
                        assertThat(fixtures.validate(fixtures.payloadFor(testCase)))
                                .as("positive schema case %s", testCase.name())
                                .isEmpty()));
    }

    @TestFactory
    Stream<DynamicTest> rejectsEveryNegativeSchemaVectorAtTheApprovedKeywordAndPath() {
        return fixtures.schemaCases().stream()
                .map(testCase -> dynamicTest(testCase.name(), () -> {
                    var violations = fixtures.validate(fixtures.payloadFor(testCase));
                    boolean matched = violations.stream().anyMatch(violation ->
                            violation.keyword().equals(testCase.expectedKeyword())
                                    && violation.instanceLocation().equals(testCase.expectedPath()));

                    assertThat(matched)
                            .as("schema case %s expected %s at %s but received %s",
                                    testCase.name(), testCase.expectedKeyword(),
                                    testCase.expectedPath(), violations)
                            .isTrue();
                }));
    }
}
```

- [x] **Step 4: Run the focused test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core -am -Dtest=TracePayloadSchemaCompatibilityTest '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: test compilation fails because `TraceContractFixtures` does not exist. Dependency or resource resolution failures do not count as RED.

- [x] **Step 5: Add the minimum fixture adapter and validator**

Create `TraceContractFixtures.java`:

```java
package io.springagentops.sdk.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

final class TraceContractFixtures {

    private static final String SCHEMA = "contracts/001/trace.schema.json";
    private static final String VECTORS = "contracts/001/test-vectors.json";
    private static final String VALID_FIXTURE = "contracts/001/examples/valid-trace-batch.json";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Schema schema;
    private final JsonNode canonicalFixture;
    private final JsonNode vectors;

    private TraceContractFixtures(Schema schema, JsonNode canonicalFixture, JsonNode vectors) {
        this.schema = schema;
        this.canonicalFixture = canonicalFixture;
        this.vectors = vectors;
    }

    static TraceContractFixtures load() {
        JsonNode schemaNode = readJson(SCHEMA);
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
        Schema schema = registry.getSchema(schemaNode.toString(), InputFormat.JSON);
        return new TraceContractFixtures(schema, readJson(VALID_FIXTURE), readJson(VECTORS));
    }

    JsonNode canonicalFixture() {
        return canonicalFixture.deepCopy();
    }

    List<ContractCase> positiveCases() {
        return cases("positiveCases");
    }

    List<ContractCase> schemaCases() {
        return cases("schemaCases");
    }

    JsonNode payloadFor(ContractCase testCase) {
        ObjectNode payload = canonicalFixture.deepCopy();
        JsonNode definition = testCase.definition();
        if (definition.hasNonNull("builder")) {
            applyBuilder(payload, definition.path("builder").asText());
        }
        for (JsonNode mutation : definition.path("mutations")) {
            applyMutation(payload, mutation);
        }
        return payload;
    }

    List<SchemaViolation> validate(JsonNode payload) {
        return schema.validate(payload.toString(), InputFormat.JSON, executionContext ->
                        executionContext.executionConfig(config -> config.formatAssertionsEnabled(true)))
                .stream()
                .map(error -> new SchemaViolation(
                        error.getKeyword(), error.getInstanceLocation().toString()))
                .toList();
    }

    private List<ContractCase> cases(String field) {
        List<ContractCase> result = new ArrayList<>();
        for (JsonNode definition : vectors.path(field)) {
            result.add(new ContractCase(
                    definition.path("name").asText(),
                    definition.path("expectedKeyword").asText(),
                    definition.path("expectedPath").asText(),
                    definition));
        }
        return List.copyOf(result);
    }

    private static void applyMutation(ObjectNode payload, JsonNode mutation) {
        String operation = requiredText(mutation, "op");
        String path = requiredText(mutation, "path");
        JsonPointer pointer = JsonPointer.compile(path);
        JsonNode parent = payload.at(pointer.head());
        JsonPointer leaf = pointer.last();

        if (parent.isObject()) {
            mutateObject((ObjectNode) parent, leaf.getMatchingProperty(), operation, mutation);
            return;
        }
        if (parent.isArray()) {
            mutateArray((ArrayNode) parent, leaf.getMatchingIndex(), operation, mutation);
            return;
        }
        throw new IllegalArgumentException("Mutation parent does not exist for " + path);
    }

    private static void mutateObject(
            ObjectNode parent, String field, String operation, JsonNode mutation) {
        switch (operation) {
            case "add", "replace" -> parent.set(field, requiredValue(mutation).deepCopy());
            case "remove" -> parent.remove(field);
            default -> throw new IllegalArgumentException("Unsupported mutation operation: " + operation);
        }
    }

    private static void mutateArray(
            ArrayNode parent, int index, String operation, JsonNode mutation) {
        switch (operation) {
            case "replace" -> parent.set(index, requiredValue(mutation).deepCopy());
            case "add" -> parent.insert(index, requiredValue(mutation).deepCopy());
            case "remove" -> parent.remove(index);
            default -> throw new IllegalArgumentException("Unsupported mutation operation: " + operation);
        }
    }

    private static void applyBuilder(ObjectNode payload, String builder) {
        switch (builder) {
            case "traceCountOverLimit" -> buildTraceCountOverLimit(payload);
            case "attributeCountOverLimit" -> buildAttributeCountOverLimit(payload);
            default -> throw new IllegalArgumentException("Unsupported schema builder: " + builder);
        }
    }

    private static void buildTraceCountOverLimit(ObjectNode payload) {
        ObjectNode template = (ObjectNode) payload.path("traces").path(0);
        ArrayNode traces = JSON.createArrayNode();
        for (int index = 1; index <= 101; index++) {
            ObjectNode trace = template.deepCopy();
            trace.put("traceId", "%032x".formatted(index));
            traces.add(trace);
        }
        payload.set("traces", traces);
    }

    private static void buildAttributeCountOverLimit(ObjectNode payload) {
        ObjectNode attributes = JSON.createObjectNode();
        for (int index = 0; index < 129; index++) {
            attributes.put("vendor.attribute." + index, index);
        }
        ((ObjectNode) payload.at("/traces/0/spans/0")).set("attributes", attributes);
    }

    private static JsonNode readJson(String resource) {
        try (InputStream input = TraceContractFixtures.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing contract test resource: " + resource);
            }
            return JSON.readTree(input);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read contract test resource: " + resource, exception);
        }
    }

    private static String requiredText(JsonNode node, String field) {
        String value = node.path(field).textValue();
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing text field: " + field);
        }
        return value;
    }

    private static JsonNode requiredValue(JsonNode mutation) {
        if (!mutation.has("value")) {
            throw new IllegalArgumentException("Mutation requires value");
        }
        return mutation.get("value");
    }

    record ContractCase(
            String name,
            String expectedKeyword,
            String expectedPath,
            JsonNode definition) {
    }

    record SchemaViolation(String keyword, String instanceLocation) {
    }
}
```

- [x] **Step 6: Run the focused test and verify GREEN**

Run the command from Step 4.

Expected: 18 tests pass: one canonical fixture, one positive dynamic case, and 16 Schema-negative dynamic cases. No semantic cases execute.

- [x] **Step 6a: Repair contract-vector enforcement exposed by the Java RED**

The Java validator proves that `retrieval-requires-retrieval-operation` fails the existing operation-name `const`, not `required`. Update that vector to expect `const` at `/traces/0/spans/0/attributes/gen_ai.operation.name`. Add a Python unit test proving a mismatched expected violation raises `ContractValidationError`, then restore the missing raise in `validate_schema_vectors` and remove the unreachable copy from `validate_positive_vectors`.

Run:

```powershell
$env:PYTHONPATH='C:\tmp\springagentops-contract-tools'
python -m unittest discover -s tools\contract-validation -p 'test_*.py' -v
```

Expected: one regression test passes. The focused Java test from Step 4 must also pass with all 18 cases.

- [x] **Step 7: Verify the runtime dependency boundary**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core dependency:tree -Dscope=compile
```

Expected: no `com.networknt`, Jackson, JUnit, AssertJ, or SLF4J artifact appears as a compile dependency of core.

- [x] **Step 8: Commit T003**

```powershell
git add -- pom.xml sdk/spring-agentops-sdk-core
git commit -m "Validate trace schema fixtures in Java"
```

---

### Task 2: Starter API Signature Bootstrap Gate

**Files:**
- Modify: `sdk/spring-agentops-spring-boot-starter/pom.xml`
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/contract/PublicApiSignatureTest.java`
- Create after RED: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/contract/PublicApiSnapshot.java`

**Interfaces:**
- Consumes: `contracts/002/public-api.json` from the test classpath and compiled production classes rooted at the code source of `SpringAgentOpsAutoConfiguration`.
- Produces: a bootstrap API signature gate that rejects a renamed/non-public auto-configuration class or an unapproved public Starter top-level class.

- [x] **Step 1: Write the failing API signature test**

Create `PublicApiSignatureTest.java`:

```java
package io.springagentops.starter.contract;

import java.io.File;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import io.springagentops.starter.autoconfigure.SpringAgentOpsAutoConfiguration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class PublicApiSignatureTest {

    private final PublicApiSnapshot snapshot = PublicApiSnapshot.load("contracts/002/public-api.json");

    @Test
    void autoConfigurationClassMatchesTheApprovedPublicSignature() throws Exception {
        Class<?> approved = Class.forName(snapshot.autoConfigurationClass());

        assertThat(approved).isEqualTo(SpringAgentOpsAutoConfiguration.class);
        assertThat(Modifier.isPublic(approved.getModifiers())).isTrue();
    }

    @Test
    void starterPublishesOnlyTheApprovedImplementedTopLevelType() throws Exception {
        assertThat(publicProductionTopLevelTypes())
                .containsExactly(snapshot.autoConfigurationClass());
    }

    private Set<String> publicProductionTopLevelTypes() throws Exception {
        Path classesRoot = Path.of(SpringAgentOpsAutoConfiguration.class
                .getProtectionDomain().getCodeSource().getLocation().toURI());
        Path packageRoot = classesRoot.resolve("io/springagentops/starter");
        Set<String> publicTypes = new TreeSet<>();

        try (Stream<Path> paths = Files.walk(packageRoot)) {
            for (Path classFile : paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".class"))
                    .filter(path -> !path.getFileName().toString().contains("$"))
                    .toList()) {
                String relative = classesRoot.relativize(classFile).toString();
                String className = relative.substring(0, relative.length() - ".class".length())
                        .replace(File.separatorChar, '.');
                Class<?> type = Class.forName(className, false,
                        SpringAgentOpsAutoConfiguration.class.getClassLoader());
                if (Modifier.isPublic(type.getModifiers())) {
                    publicTypes.add(type.getName());
                }
            }
        }
        return publicTypes;
    }
}
```

- [x] **Step 2: Run the focused test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-boot-starter -am -Dtest=PublicApiSignatureTest '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: test compilation fails because `PublicApiSnapshot` does not exist. The existing disabled Starter test must not be changed.

- [x] **Step 3: Wire the approved snapshot as a test resource**

Boot 3.5's Starter test dependency graph does not include Jackson Databind. Add an explicit test-scoped `com.fasterxml.jackson.core:jackson-databind` dependency (version managed by the Boot BOM), then add this build section to `sdk/spring-agentops-spring-boot-starter/pom.xml` after dependencies:

```xml
<build>
    <testResources>
        <testResource>
            <directory>${maven.multiModuleProjectDirectory}/specs/002-spring-boot-starter/contracts</directory>
            <targetPath>contracts/002</targetPath>
            <includes>
                <include>public-api.json</include>
            </includes>
        </testResource>
    </testResources>
</build>
```

- [x] **Step 4: Add the minimum snapshot reader**

Create `PublicApiSnapshot.java`:

```java
package io.springagentops.starter.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

record PublicApiSnapshot(String autoConfigurationClass) {

    private static final ObjectMapper JSON = new ObjectMapper();

    static PublicApiSnapshot load(String resource) {
        try (InputStream input = PublicApiSnapshot.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing public API snapshot: " + resource);
            }
            JsonNode root = JSON.readTree(input);
            String autoConfigurationClass = root.path("autoConfigurationClass").textValue();
            if (autoConfigurationClass == null || autoConfigurationClass.isBlank()) {
                throw new IllegalArgumentException(
                        "Public API snapshot is missing autoConfigurationClass");
            }
            return new PublicApiSnapshot(autoConfigurationClass);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read public API snapshot: " + resource, exception);
        }
    }
}
```

- [x] **Step 5: Run the focused test and verify GREEN**

Run the command from Step 2.

Expected: two API signature tests pass; the current public production top-level set contains only `SpringAgentOpsAutoConfiguration`.

- [x] **Step 6: Run the complete Starter regression tests**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-boot-starter -am test
```

Expected: three tests pass: the existing disabled Starter behavior and two API signature checks.

- [x] **Step 7: Commit T012**

```powershell
git add -- sdk/spring-agentops-spring-boot-starter
git commit -m "Lock Starter bootstrap API signature"
```

---

### Task 3: Full Contract Verification

**Files:**
- Verify only; no production files.

**Interfaces:**
- Consumes: both committed task slices.
- Produces: fresh evidence that Maven and canonical Python contract gates agree.

- [x] **Step 1: Run the full Maven reactor**

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress test
```

Expected: all five reactor projects succeed; 21 tests pass in total: 18 core contract cases and 3 Starter tests.

- [x] **Step 2: Run the canonical Python contract suite**

```powershell
$env:PYTHONPATH='C:\tmp\springagentops-contract-tools'
python .\tools\contract-validation\validate_contracts.py
```

Expected: every validation line reports `PASS`, including 16 Schema-negative vectors, 9 semantic-negative vectors, Starter contracts, workflow, serialized artifacts, and local Markdown links.

- [x] **Step 3: Verify the committed diff and clean tree**

```powershell
git diff --check e7babfc..HEAD
git status --short --branch
git log -5 --oneline
```

Expected: no diff-check errors; `git status` reports only `## main`; commits for T003 and T012 are present after the design commit.

## Self-review

- Spec coverage: Task 1 covers T003/FR-ST-007 with the canonical fixture, one positive vector, and all 16 Schema-negative vectors. Task 2 covers T012 by checking the exact auto-configuration FQCN, visibility, and the current compiled public Starter surface.
- Scope boundary: all validation libraries, fixture adapters, snapshot readers, and scanners are test-only; no runtime core or Starter dependency is added.
- Semantic boundary: `semanticCases` never enter the Java test loop and remain verified by the canonical Python suite.
- Completeness scan: every code-changing step contains exact content and every verification step has an expected result.
- Type consistency: all test references match the package-private APIs defined in the same task; resource paths match their Maven `targetPath` values exactly.
