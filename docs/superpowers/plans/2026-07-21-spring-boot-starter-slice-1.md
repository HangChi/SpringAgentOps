# Spring Boot Starter Slice 1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Establish the Java 21 Maven reactor and prove that adding the Starter has zero auto-configuration side effects unless `springagentops.enabled=true`.

**Architecture:** Create three SDK modules but implement behavior only in the Starter module. The first TDD tracer bullet imports one auto-configuration class whose class-level property condition prevents the configuration from entering a disabled application context.

**Tech Stack:** Java 21, Maven Wrapper, Spring Boot 3.5.14, Spring AI compatibility contract 1.1.x, JUnit 5, AssertJ, Spring Boot `ApplicationContextRunner`.

## Global Constraints

- Java release is 21; Spring Boot support line is 3.5.x; Spring AI support line is 1.1.x.
- Build entry point is Maven Wrapper and the version is `0.0.1-SNAPSHOT`.
- Modules are `spring-agentops-sdk-core`, `spring-agentops-spring-ai`, and `spring-agentops-spring-boot-starter`.
- `springagentops.enabled` defaults to false; disabled mode creates no listener, queue thread, or network client.
- No production code may be written before its failing test is observed.
- Content collection remains disabled and no transport, queue, or Spring AI adapter is implemented in this slice.

---

### Task 1: Maven Reactor Baseline

**Files:**
- Create: `pom.xml`
- Create: `sdk/pom.xml`
- Create: `sdk/spring-agentops-sdk-core/pom.xml`
- Create: `sdk/spring-agentops-spring-ai/pom.xml`
- Create: `sdk/spring-agentops-spring-boot-starter/pom.xml`
- Generate: `.mvn/wrapper/maven-wrapper.properties`
- Generate: `mvnw`
- Generate: `mvnw.cmd`

**Interfaces:**
- Produces: a Java 21 Maven reactor with the three approved artifact IDs.
- Consumes: no production Java types.

- [ ] **Step 1: Create the root reactor POM**

Use `io.springagentops:springagentops:0.0.1-SNAPSHOT`, packaging `pom`, module `sdk`, Spring Boot parent `3.5.14`, property `spring-ai.version=1.1.7`, and import `org.springframework.ai:spring-ai-bom` in dependency management.

- [ ] **Step 2: Create the SDK aggregator and three module POMs**

The core and Spring AI modules contain no dependencies in this slice. The Starter module depends on `spring-boot-autoconfigure`, `spring-boot-configuration-processor` as optional, and `spring-boot-starter-test` in test scope.

- [ ] **Step 3: Generate Maven Wrapper**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
mvn wrapper:wrapper -Dmaven=3.9.11
```

Expected: wrapper scripts and `.mvn/wrapper/maven-wrapper.properties` are created.

- [ ] **Step 4: Verify the empty reactor**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress test
```

Expected: `BUILD SUCCESS`, three SDK modules compiled, zero tests, no warnings from project code.

- [ ] **Step 5: Commit the build baseline**

```powershell
git add -- pom.xml sdk .mvn mvnw mvnw.cmd
git commit -m "Initialize Starter Maven modules"
```

### Task 2: Disabled Starter Has Zero Auto-configuration

**Files:**
- Create: `sdk/spring-agentops-spring-boot-starter/src/test/java/io/springagentops/starter/autoconfigure/DisabledStarterHasZeroSideEffectsTest.java`
- Create after RED: `sdk/spring-agentops-spring-boot-starter/src/main/java/io/springagentops/starter/autoconfigure/SpringAgentOpsAutoConfiguration.java`
- Create after GREEN: `sdk/spring-agentops-spring-boot-starter/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`

**Interfaces:**
- Produces: `io.springagentops.starter.autoconfigure.SpringAgentOpsAutoConfiguration`, whose class name is the only promised auto-configuration surface.
- Consumes: Spring Boot `AutoConfiguration`, `ConditionalOnProperty`, `ApplicationContextRunner`.

- [ ] **Step 1: Write the failing test**

```java
package io.springagentops.starter.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

final class DisabledStarterHasZeroSideEffectsTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SpringAgentOpsAutoConfiguration.class));

    @Test
    void doesNotLoadAutoConfigurationWhenTheEnablePropertyIsAbsent() {
        contextRunner.run(context ->
                org.assertj.core.api.Assertions.assertThat(context)
                        .doesNotHaveBean(SpringAgentOpsAutoConfiguration.class));
    }
}
```

- [ ] **Step 2: Run the test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress -pl sdk/spring-agentops-spring-boot-starter -am -Dtest=DisabledStarterHasZeroSideEffectsTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL during test compilation because `SpringAgentOpsAutoConfiguration` does not exist. This is the missing public behavior, not a typo or environment failure.

- [ ] **Step 3: Write the minimum implementation**

```java
package io.springagentops.starter.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@AutoConfiguration
@ConditionalOnProperty(prefix = "springagentops", name = "enabled", havingValue = "true")
public class SpringAgentOpsAutoConfiguration {
}
```

Create the imports file with exactly:

```text
io.springagentops.starter.autoconfigure.SpringAgentOpsAutoConfiguration
```

- [ ] **Step 4: Run the focused test and verify GREEN**

Run the command from Step 2.

Expected: one test passes; no Starter runtime bean, listener, executor, or transport is created.

- [ ] **Step 5: Run the full reactor and contract suite**

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd --batch-mode --no-transfer-progress test
$env:PYTHONPATH='C:\tmp\springagentops-contract-tools'
python .\tools\contract-validation\validate_contracts.py
```

Expected: Maven `BUILD SUCCESS`; contract validation reports Starter contracts and all repository links as PASS.

- [ ] **Step 6: Commit the first TDD slice**

```powershell
git add -- sdk/spring-agentops-spring-boot-starter
git commit -m "Disable Starter auto-configuration by default"
```

## Self-review

- Spec coverage: this batch covers T002 and the first T010/T011 behavior only; queue, transport, content and Observation mapping remain explicitly out of scope.
- Placeholder scan: no TBD/TODO or unspecified code step remains.
- Type consistency: the auto-configuration FQCN matches `contracts/public-api.json`; module/artifact names match clarification Q-011.
