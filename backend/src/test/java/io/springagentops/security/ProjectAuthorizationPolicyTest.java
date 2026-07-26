package io.springagentops.security;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

final class ProjectAuthorizationPolicyTest {

    private final ProjectAuthorizationPolicy policy = new ProjectAuthorizationPolicy();

    @Test
    void anonymousAndUnknownActionsAreDeniedByDefault() {
        assertThat(policy.isAllowed(null, ProjectPermission.PROJECT_READ, false)).isFalse();
        assertThat(policy.isAllowed(ProjectRole.OWNER, null, false)).isFalse();
    }

    @ParameterizedTest
    @MethodSource("roleMatrix")
    void serverSideRoleMatrixMatchesTheSecurityContract(
            ProjectRole role, Set<ProjectPermission> expected) {
        for (ProjectPermission permission : ProjectPermission.values()) {
            assertThat(policy.isAllowed(role, permission, false))
                    .as("%s %s", role, permission)
                    .isEqualTo(expected.contains(permission));
        }
    }

    @Test
    void archivedProjectsAllowOnlyHistoricalReads() {
        assertThat(policy.isAllowed(ProjectRole.OWNER, ProjectPermission.PROJECT_UPDATE, true))
                .isFalse();
        assertThat(policy.isAllowed(ProjectRole.MAINTAINER, ProjectPermission.DATA_MANAGE, true))
                .isFalse();
        assertThat(policy.isAllowed(ProjectRole.VIEWER, ProjectPermission.PROJECT_READ, true))
                .isTrue();
        assertThat(policy.isAllowed(ProjectRole.MAINTAINER, ProjectPermission.AUDIT_READ, true))
                .isTrue();
    }

    private static Stream<Arguments> roleMatrix() {
        Set<ProjectPermission> reads = EnumSet.of(
                ProjectPermission.PROJECT_READ,
                ProjectPermission.ENVIRONMENT_READ,
                ProjectPermission.POLICY_READ,
                ProjectPermission.DATA_READ,
                ProjectPermission.RUN_READ);
        Set<ProjectPermission> developer = EnumSet.copyOf(reads);
        developer.add(ProjectPermission.RUN_EXECUTE);
        Set<ProjectPermission> maintainer = EnumSet.copyOf(developer);
        maintainer.addAll(EnumSet.of(
                ProjectPermission.ENVIRONMENT_MANAGE,
                ProjectPermission.POLICY_MANAGE,
                ProjectPermission.DATA_MANAGE,
                ProjectPermission.AUDIT_READ));
        return Stream.of(
                Arguments.of(ProjectRole.OWNER, EnumSet.allOf(ProjectPermission.class)),
                Arguments.of(ProjectRole.MAINTAINER, maintainer),
                Arguments.of(ProjectRole.DEVELOPER, developer),
                Arguments.of(ProjectRole.VIEWER, reads));
    }
}
