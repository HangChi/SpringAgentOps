package io.springagentops.trace;

import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

final class TraceStorageArchitectureTest {

    @Test
    void publicStoragePortsDoNotExposeJdbcJpaS3OrFilePaths() {
        noClasses()
                .that().areInterfaces()
                .and().resideInAPackage("io.springagentops.trace")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "java.sql..",
                        "java.nio.file..",
                        "javax.persistence..",
                        "jakarta.persistence..",
                        "software.amazon.awssdk..")
                .check(new com.tngtech.archunit.core.importer.ClassFileImporter()
                        .importPackages("io.springagentops.trace"));
    }
}
