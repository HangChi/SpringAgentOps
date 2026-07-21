# ChatModel Observation RED Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add and commit T020's intentionally failing integration test proving that a completed Spring AI 1.1.7 ChatModel Observation must become one 001 Schema-valid MODEL Span.

**Architecture:** The test drives a real `ChatModelObservationContext` through Micrometer's `ObservationRegistry` and a wished-for `ChatModelObservationHandler`. The handler boundary emits a Spring-AI-free core record, and a wished-for core serializer produces the TraceBatch bytes validated against the approved 001 Draft 2020-12 schema. T020 stops at the verified compile-time RED; T021 owns every production type referenced by the test.

**Tech Stack:** Java 21, Maven Wrapper 3.9.11, Spring AI 1.1.7 `spring-ai-model`, Micrometer Observation 1.15.x, Jackson 2, NetworkNT JSON Schema Validator 2.0.4, JUnit 5, AssertJ.

## Global Constraints

- Work directly on the current `main` checkout; do not create a worktree or branch.
- Do not use subagents.
- Use Spring AI 1.1.7 from the root BOM and Java release 21.
- `spring-agentops-sdk-core` must not depend on Spring AI.
- T020 adds no production implementation; it must finish with an intentional focused-test compilation failure.
- The RED is valid only when all external dependencies and schema resources resolve and every missing symbol is a project-owned T021 type.
- The test must use a real `ChatModelObservationContext` and `ObservationRegistry`; it must not invoke a full ChatModel or mock framework internals.
- Content remains `NOT_CAPTURED`; prompt/completion text must not enter attributes.
- Export only the approved input/output token attributes. Do not add `gen_ai.usage.total_tokens`.
- Queue, HTTP, retry, Tool mapping, streaming, optional-field handling, and trace-context concurrency are outside T020.

---

### Task 1: Completed ChatModel Observation Contract RED

**Files:**
- Modify: `sdk/spring-agentops-spring-ai/pom.xml`
- Create: `sdk/spring-agentops-spring-ai/src/test/java/io/springagentops/springai/contract/TraceSchemaAssertions.java`
- Create: `sdk/spring-agentops-spring-ai/src/test/java/io/springagentops/springai/contract/CompletedChatModelObservationProducesModelSpanTest.java`
- Modify: `specs/002-spring-boot-starter/tasks.md`

**File responsibilities:**
- The module POM owns only Spring AI/core linkage and test-only schema dependencies/resources.
- `TraceSchemaAssertions` owns Draft 2020-12 validation of serialized bytes; it contains no observation setup.
- `CompletedChatModelObservationProducesModelSpanTest` owns the real observation lifecycle and public behavior assertions.
- `tasks.md` records the verified RED only after the focused command fails for the intended reason.

**Consumes:**
- `org.springframework.ai.chat.observation.ChatModelObservationContext.builder().prompt(Prompt).provider(String).build()`.
- `ChatModelObservationContext.setResponse(ChatResponse)`.
- `ChatModelObservationDocumentation.CHAT_MODEL_OPERATION.observation(...)`.
- `specs/001-trace-event-contract/contracts/trace.schema.json` copied to `contracts/001/trace.schema.json` on the test classpath.

**Wished-for T021 interfaces referenced but deliberately not implemented by T020:**

```java
package io.springagentops.sdk;

public interface TelemetryIdGenerator {
    String newTraceId();
    String newSpanId();
    String newIdempotencyKey();
}
```

```java
package io.springagentops.sdk.internal;

import java.time.Instant;
import java.util.Map;

public record CompletedSpanRecord(
        String traceId,
        String spanId,
        String parentSpanId,
        String traceFlags,
        String type,
        String kind,
        String name,
        Instant startedAt,
        Instant endedAt,
        String status,
        Map<String, Object> attributes,
        String inputState,
        String outputState) {
}
```

```java
package io.springagentops.sdk.internal;

@FunctionalInterface
public interface CompletedSpanSink {
    void accept(CompletedSpanRecord record);
}
```

```java
package io.springagentops.sdk.internal;

import java.util.Map;

public record ResourceIdentity(
        String serviceName,
        String environment,
        Map<String, Object> attributes) {
}
```

```java
package io.springagentops.sdk.internal;

import java.time.Instant;

public final class TraceBatchJsonSerializer {
    public TraceBatchJsonSerializer(String sourceName, String sourceVersion);
    public byte[] serialize(
            Instant sentAt,
            ResourceIdentity resource,
            CompletedSpanRecord record);
}
```

```java
package io.springagentops.springai.observation;

import java.time.Clock;

import io.micrometer.observation.ObservationHandler;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.internal.CompletedSpanSink;
import org.springframework.ai.chat.observation.ChatModelObservationContext;

public final class ChatModelObservationHandler
        implements ObservationHandler<ChatModelObservationContext> {
    public ChatModelObservationHandler(
            CompletedSpanSink sink,
            TelemetryIdGenerator idGenerator,
            Clock clock);
}
```

- [ ] **Step 1: Wire Spring AI, core, and test-only schema dependencies**

Replace the empty body after `artifactId` in `sdk/spring-agentops-spring-ai/pom.xml` with:

```xml
    <dependencies>
        <dependency>
            <groupId>io.springagentops</groupId>
            <artifactId>spring-agentops-sdk-core</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-model</artifactId>
        </dependency>
        <dependency>
            <groupId>com.networknt</groupId>
            <artifactId>json-schema-validator</artifactId>
            <version>${json-schema-validator.version}</version>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>com.fasterxml.jackson.core</groupId>
            <artifactId>jackson-databind</artifactId>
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
                </includes>
            </testResource>
        </testResources>
    </build>
```

- [ ] **Step 2: Resolve dependencies and prove the external test harness before adding the RED**

The current workstation's default Maven user settings route all repositories to an HTTP mirror that Maven blocks. Create the untracked temporary file `C:\tmp\springagentops-maven-central-settings.xml` with this exact content and do not add it to Git:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0"
          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
          xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.2.0 https://maven.apache.org/xsd/settings-1.2.0.xsd">
    <localRepository>D:\env\maven-local-repository</localRepository>
    <mirrors>
        <mirror>
            <id>maven-central-https</id>
            <name>Maven Central HTTPS</name>
            <url>https://repo.maven.apache.org/maven2</url>
            <mirrorOf>*</mirrorOf>
        </mirror>
    </mirrors>
</settings>
```

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --settings C:\tmp\springagentops-maven-central-settings.xml --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-ai -am test
```

Expected: `BUILD SUCCESS`, the schema is copied to `target/test-classes/contracts/001`, and the spring-ai module reports no tests to run. Any dependency or resource failure must be fixed before proceeding.

- [ ] **Step 3: Add the focused schema assertion helper**

Create `TraceSchemaAssertions.java`:

```java
package io.springagentops.springai.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

import static org.assertj.core.api.Assertions.assertThat;

final class TraceSchemaAssertions {

    private static final String SCHEMA_RESOURCE = "contracts/001/trace.schema.json";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Schema SCHEMA = loadSchema();

    private TraceSchemaAssertions() {
    }

    static JsonNode assertValid(byte[] payload) {
        var violations = SCHEMA.validate(
                new String(payload, java.nio.charset.StandardCharsets.UTF_8),
                InputFormat.JSON,
                executionContext -> executionContext.executionConfig(
                        config -> config.formatAssertionsEnabled(true)));
        assertThat(violations).as("001 TraceBatch schema violations").isEmpty();
        try {
            return JSON.readTree(payload);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot parse serialized TraceBatch", exception);
        }
    }

    private static Schema loadSchema() {
        try (InputStream input = TraceSchemaAssertions.class.getClassLoader()
                .getResourceAsStream(SCHEMA_RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing contract resource: " + SCHEMA_RESOURCE);
            }
            JsonNode schema = JSON.readTree(input);
            return SchemaRegistry
                    .withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(schema.toString(), InputFormat.JSON);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read TraceBatch schema", exception);
        }
    }
}
```

- [ ] **Step 4: Write the failing real-observation integration test**

Create `CompletedChatModelObservationProducesModelSpanTest.java`:

```java
package io.springagentops.springai.contract;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.CompletedSpanSink;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import io.springagentops.springai.observation.ChatModelObservationHandler;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.observation.ChatModelObservationConvention;
import org.springframework.ai.chat.observation.ChatModelObservationDocumentation;
import org.springframework.ai.chat.observation.DefaultChatModelObservationConvention;
import org.springframework.ai.chat.prompt.DefaultChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import static org.assertj.core.api.Assertions.assertThat;

final class CompletedChatModelObservationProducesModelSpanTest {

    private static final Instant OBSERVED_AT = Instant.parse("2026-07-20T10:00:00Z");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String SPAN_ID = "00f067aa0ba902b7";

    @Test
    void completedChatModelObservationProducesOneSchemaValidModelSpan() {
        List<CompletedSpanRecord> records = new ArrayList<>();
        CompletedSpanSink sink = records::add;
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ChatModelObservationHandler(
                sink, deterministicIds(), Clock.fixed(OBSERVED_AT, ZoneOffset.UTC)));

        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel("gpt-4.1-mini");
        ChatModelObservationContext context = ChatModelObservationContext.builder()
                .prompt(new Prompt("secret prompt", options))
                .provider("openai")
                .build();

        ChatModelObservationConvention customConvention = null;
        Observation observation = ChatModelObservationDocumentation.CHAT_MODEL_OPERATION
                .observation(
                        customConvention,
                        new DefaultChatModelObservationConvention(),
                        () -> context,
                        registry)
                .start();
        context.setResponse(new ChatResponse(
                List.of(new Generation(new AssistantMessage("secret completion"))),
                ChatResponseMetadata.builder()
                        .id("response-1")
                        .model("gpt-4.1-mini-2026-04-14")
                        .usage(new DefaultUsage(128, 42, 170))
                        .build()));

        assertThat(records).as("records before Observation stop").isEmpty();
        observation.stop();

        assertThat(records).hasSize(1);
        byte[] payload = new TraceBatchJsonSerializer("springagentops-java", "0.0.1")
                .serialize(
                        OBSERVED_AT.plusSeconds(1),
                        new ResourceIdentity("checkout-api", "test", Map.of()),
                        records.get(0));
        var batch = TraceSchemaAssertions.assertValid(payload);
        var span = batch.at("/traces/0/spans/0");

        assertThat(batch.at("/traces/0/traceId").asText()).isEqualTo(TRACE_ID);
        assertThat(span.path("spanId").asText()).isEqualTo(SPAN_ID);
        assertThat(span.path("type").asText()).isEqualTo("MODEL");
        assertThat(span.path("kind").asText()).isEqualTo("CLIENT");
        assertThat(span.path("status").path("code").asText()).isEqualTo("OK");
        assertThat(span.path("startedAt").asText()).isEqualTo("2026-07-20T10:00:00Z");
        assertThat(span.path("endedAt").asText()).isEqualTo("2026-07-20T10:00:00Z");
        assertThat(span.at("/attributes/gen_ai.operation.name").asText()).isEqualTo("chat");
        assertThat(span.at("/attributes/gen_ai.provider.name").asText()).isEqualTo("openai");
        assertThat(span.at("/attributes/gen_ai.request.model").asText())
                .isEqualTo("gpt-4.1-mini");
        assertThat(span.at("/attributes/gen_ai.response.model").asText())
                .isEqualTo("gpt-4.1-mini-2026-04-14");
        assertThat(span.at("/attributes/gen_ai.usage.input_tokens").asInt()).isEqualTo(128);
        assertThat(span.at("/attributes/gen_ai.usage.output_tokens").asInt()).isEqualTo(42);
        assertThat(span.at("/attributes/gen_ai.usage.total_tokens").isMissingNode()).isTrue();
        assertThat(span.at("/input/state").asText()).isEqualTo("NOT_CAPTURED");
        assertThat(span.at("/output/state").asText()).isEqualTo("NOT_CAPTURED");
        assertThat(span.toString()).doesNotContain("secret prompt", "secret completion");
    }

    private static TelemetryIdGenerator deterministicIds() {
        return new TelemetryIdGenerator() {
            @Override
            public String newTraceId() {
                return TRACE_ID;
            }

            @Override
            public String newSpanId() {
                return SPAN_ID;
            }

            @Override
            public String newIdempotencyKey() {
                return "00112233445566778899aabbccddeeff";
            }
        };
    }
}
```

- [ ] **Step 5: Run the focused command and verify the intended RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --settings C:\tmp\springagentops-maven-central-settings.xml --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-ai -am -Dtest=CompletedChatModelObservationProducesModelSpanTest '-Dsurefire.failIfNoSpecifiedTests=false' test
```

Expected: `BUILD FAILURE` during `springagentops-spring-ai:testCompile`. Every `cannot find symbol` or missing-package error must refer only to these project-owned T021 types:

- `io.springagentops.sdk.TelemetryIdGenerator`
- `io.springagentops.sdk.internal.CompletedSpanRecord`
- `io.springagentops.sdk.internal.CompletedSpanSink`
- `io.springagentops.sdk.internal.ResourceIdentity`
- `io.springagentops.sdk.internal.TraceBatchJsonSerializer`
- `io.springagentops.springai.observation.ChatModelObservationHandler`

Any missing Spring AI, Micrometer, Jackson, NetworkNT, JUnit, AssertJ, or schema resource is an invalid RED and must be corrected without adding production code.

- [ ] **Step 6: Verify unaffected baselines while preserving the intentional RED**

Run the modules that do not contain T020's intentional failing test:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --settings C:\tmp\springagentops-maven-central-settings.xml --batch-mode --no-transfer-progress -pl sdk/spring-agentops-sdk-core,sdk/spring-agentops-spring-boot-starter -am test
$env:PYTHONDONTWRITEBYTECODE='1'
$env:PYTHONPATH='C:\tmp\springagentops-contract-tools'
python -m unittest discover -s tools\contract-validation -p 'test_*.py' -v
python .\tools\contract-validation\validate_contracts.py
```

Expected: core has 18 passing tests, Starter has 4 passing tests, the Python regression has 1 passing test, and every contract validation line is `PASS`.

- [ ] **Step 7: Record T020 RED and commit separately from T021**

Change only the T020 checkbox in `specs/002-spring-boot-starter/tasks.md`:

```markdown
- [x] **T020 RED** 编写 completed ChatModel observation → 一个 schema-valid MODEL Span 的集成测试。需求：FR-ST-004、007。
```

Run:

```powershell
git diff --check
git add -- sdk/spring-agentops-spring-ai specs/002-spring-boot-starter/tasks.md
git diff --cached --check
git commit -m "Specify ChatModel observation MODEL Span"
git status --short --branch
```

Expected: the commit succeeds, `git status` reports only `## main`, and the full Maven reactor remains intentionally RED until T021 implements the six project-owned types above.

## Self-Review

- Spec coverage: the plan uses a real Spring AI 1.1.7 context and Observation lifecycle, checks no emission before stop, validates the produced bytes against the 001 schema, covers MODEL identity/status/time/model/provider/input-output token mapping, and enforces NOT_CAPTURED content.
- Scope: the plan contains no production implementation and does not enter queue, transport, Tool, streaming, optional-data, or trace-context slices.
- Dependency boundary: only `spring-agentops-spring-ai` depends on Spring AI; core remains Spring-AI-free.
- Type consistency: every absent project-owned import in the RED test is declared with its intended T021 signature in the Interfaces section.
- Contract consistency: the test provides total tokens to Spring AI but explicitly rejects an unapproved total-token output attribute.
- Environment: the temporary HTTPS Maven settings file is outside the repository and must never be staged.
