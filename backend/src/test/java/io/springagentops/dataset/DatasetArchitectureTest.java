package io.springagentops.dataset;

import java.security.Principal;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

final class DatasetArchitectureTest {

    @Test
    void publicDatasetPortsDoNotExposePersistenceAndOperationsLeadWithProjectScope() {
        noClasses()
                .that().areInterfaces()
                .and().resideInAPackage("io.springagentops.dataset")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "java.sql..", "javax.persistence..", "jakarta.persistence..", "org.springframework.jdbc..")
                .check(new com.tngtech.archunit.core.importer.ClassFileImporter()
                        .importPackages("io.springagentops.dataset"));

        assertThat(Arrays.stream(DatasetManagement.class.getDeclaredMethods())
                .filter(method -> !method.isDefault()))
                .allSatisfy(method -> assertThat(method.getParameterTypes()[0])
                        .as(method.getName() + " first parameter").isEqualTo(String.class));
    }

    @Test
    void productionFallbackAuthorizerDeniesReadsAndWrites() {
        DatasetProjectAuthorizer authorizer = new DatasetConfiguration()
                .defaultDenyingDatasetProjectAuthorizer();
        Principal principal = () -> "user-123";

        assertThat(authorizer.canRead(principal, "project-alpha")).isFalse();
        assertThat(authorizer.canWrite(principal, "project-alpha")).isFalse();
    }
}
