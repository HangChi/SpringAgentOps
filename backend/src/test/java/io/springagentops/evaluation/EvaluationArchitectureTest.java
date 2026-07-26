package io.springagentops.evaluation;

import java.security.Principal;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

final class EvaluationArchitectureTest {
    @Test
    void publicPortsHidePersistenceAndManagementIsProjectScoped() {
        noClasses().that().areInterfaces().and().resideInAPackage("io.springagentops.evaluation")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "java.sql..", "javax.persistence..", "jakarta.persistence..", "org.springframework.jdbc..")
                .check(new com.tngtech.archunit.core.importer.ClassFileImporter()
                        .importPackages("io.springagentops.evaluation"));
        assertThat(Arrays.stream(EvaluationManagement.class.getDeclaredMethods()))
                .allSatisfy(method -> assertThat(method.getParameterTypes()[0])
                        .as(method.getName() + " first parameter").isEqualTo(String.class));
        assertThat(Arrays.stream(BaselineComparisonManagement.class.getDeclaredMethods()))
                .allSatisfy(method -> assertThat(method.getParameterTypes()[0])
                        .as(method.getName() + " first parameter").isEqualTo(String.class));
        assertThat(Arrays.stream(QualityGateManagement.class.getDeclaredMethods()))
                .allSatisfy(method -> assertThat(method.getParameterTypes()[0])
                        .as(method.getName() + " first parameter").isEqualTo(String.class));
    }

    @Test
    void productionFallbackAuthorizerDeniesAccess() {
        EvaluationProjectAuthorizer authorizer = new EvaluationConfiguration()
                .defaultDenyingEvaluationProjectAuthorizer();
        Principal principal = () -> "user-1";
        assertThat(authorizer.canRead(principal, "project-alpha")).isFalse();
        assertThat(authorizer.canWrite(principal, "project-alpha")).isFalse();
    }
}
