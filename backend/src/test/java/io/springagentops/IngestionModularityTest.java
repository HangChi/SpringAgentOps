package io.springagentops;

import io.springagentops.ingestion.IngestionProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.core.ApplicationModules;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

final class IngestionModularityTest {

    @Test
    void springModulithVerifiesTheIngestionModule() {
        ApplicationModules.of(SpringAgentOpsModuleRoot.class).verify();
    }

    @Test
    void ingestionNeverDependsOnAnyRepositoryPackage() {
        noClasses()
                .that().resideInAPackage("..ingestion..")
                .should().dependOnClassesThat().resideInAnyPackage("..repository..")
                .check(new com.tngtech.archunit.core.importer.ClassFileImporter()
                        .importPackages("io.springagentops.ingestion"));
    }

    @Test
    void idempotencyRetentionIsAtLeast24Hours() {
        assertThat(IngestionProperties.defaults().idempotencyRetention())
                .isGreaterThanOrEqualTo(java.time.Duration.ofHours(24));
    }

    @SpringBootApplication
    private static final class SpringAgentOpsModuleRoot {
    }
}
