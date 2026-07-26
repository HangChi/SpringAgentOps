package io.springagentops.security;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Closed, server-side authorization matrix for Project resources. */
public final class ProjectAuthorizationPolicy {

    private static final Set<ProjectPermission> ARCHIVED_READS = EnumSet.of(
            ProjectPermission.PROJECT_READ,
            ProjectPermission.ENVIRONMENT_READ,
            ProjectPermission.POLICY_READ,
            ProjectPermission.DATA_READ,
            ProjectPermission.RUN_READ,
            ProjectPermission.AUDIT_READ);

    private final Map<ProjectRole, Set<ProjectPermission>> permissions;

    public ProjectAuthorizationPolicy() {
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
        EnumMap<ProjectRole, Set<ProjectPermission>> matrix = new EnumMap<>(ProjectRole.class);
        matrix.put(ProjectRole.OWNER, EnumSet.allOf(ProjectPermission.class));
        matrix.put(ProjectRole.MAINTAINER, maintainer);
        matrix.put(ProjectRole.DEVELOPER, developer);
        matrix.put(ProjectRole.VIEWER, reads);
        permissions = Map.copyOf(matrix);
    }

    public boolean isAllowed(
            ProjectRole role, ProjectPermission permission, boolean projectArchived) {
        if (role == null || permission == null) {
            return false;
        }
        Set<ProjectPermission> allowed = permissions.get(role);
        if (allowed == null || !allowed.contains(permission)) {
            return false;
        }
        return !projectArchived || ARCHIVED_READS.contains(permission);
    }
}
