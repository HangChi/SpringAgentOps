package io.springagentops.trace.query;

import java.security.Principal;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

final class TraceQueryArchitectureTest {

    @Test
    void publicQueryPortsDoNotExposePersistenceTypesAndAlwaysLeadWithProjectScope() {
        noClasses()
                .that().areInterfaces()
                .and().resideInAPackage("io.springagentops.trace.query")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "java.sql..",
                        "java.nio.file..",
                        "javax.persistence..",
                        "jakarta.persistence..",
                        "org.springframework.jdbc..")
                .check(new com.tngtech.archunit.core.importer.ClassFileImporter()
                        .importPackages("io.springagentops.trace.query"));

        assertThat(Arrays.stream(TraceQueryRepository.class.getDeclaredMethods()))
                .allSatisfy(method -> assertThat(method.getParameterTypes()[0])
                        .as(method.getName() + " first parameter")
                        .isEqualTo(String.class));
    }

    @Test
    void productionFallbackAuthorizerDeniesEveryProject() {
        Principal principal = () -> "authenticated-user";

        assertThat(new TraceQueryConfiguration()
                .defaultDenyingProjectAccessAuthorizer()
                .canRead(principal, "project-alpha"))
                .isFalse();
    }
}
