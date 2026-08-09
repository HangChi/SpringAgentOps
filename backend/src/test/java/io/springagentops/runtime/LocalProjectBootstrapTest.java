package io.springagentops.runtime;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.security.AuditEvent;
import io.springagentops.security.CapturePolicyRepository;
import io.springagentops.security.CapturePolicyService;
import io.springagentops.security.CapturePolicyVersion;
import io.springagentops.security.LocalProjectBootstrap;
import io.springagentops.security.Project;
import io.springagentops.security.ProjectAuthorizationPolicy;
import io.springagentops.security.ProjectEnvironment;
import io.springagentops.security.ProjectManagement;
import io.springagentops.security.ProjectRepository;
import io.springagentops.security.ProjectRole;
import io.springagentops.security.ProjectSlugDirectory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class LocalProjectBootstrapTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void repeatedBootstrapCreatesOneProjectOwnerEnvironmentAndDisabledPolicy() {
        InMemoryProjects projects = new InMemoryProjects();
        InMemorySlugs slugs = new InMemorySlugs();
        InMemoryPolicies policies = new InMemoryPolicies();
        List<AuditEvent> audit = new ArrayList<>();
        ProjectManagement management = new ProjectManagement(
                projects, new ProjectAuthorizationPolicy(), audit::add, CLOCK);
        CapturePolicyService capture = new CapturePolicyService(policies, audit::add, CLOCK);
        LocalProjectBootstrap bootstrap = new LocalProjectBootstrap(
                management,
                projects,
                slugs,
                policies,
                capture,
                "project-alpha",
                "development");

        bootstrap.run();
        bootstrap.run();

        UUID projectId = slugs.resolve("project-alpha").orElseThrow();
        assertThat(projects.values).hasSize(1);
        assertThat(projects.role(projectId, "local-quickstart")).contains(ProjectRole.OWNER);
        assertThat(projects.findEnvironmentByName(projectId, "development")).isPresent();
        assertThat(policies.current(projectId)).get()
                .extracting(CapturePolicyVersion::captureEnabled)
                .isEqualTo(false);
        assertThat(policies.values).hasSize(1);
    }

    private static final class InMemorySlugs implements ProjectSlugDirectory {
        private final Map<String, UUID> bySlug = new HashMap<>();

        @Override
        public Optional<UUID> resolve(String slug) {
            return Optional.ofNullable(bySlug.get(slug));
        }

        @Override
        public Optional<String> slug(UUID projectId) {
            return bySlug.entrySet().stream()
                    .filter(entry -> entry.getValue().equals(projectId))
                    .map(Map.Entry::getKey)
                    .findFirst();
        }

        @Override
        public void link(String slug, UUID projectId) {
            bySlug.putIfAbsent(slug, projectId);
        }
    }

    private static final class InMemoryProjects implements ProjectRepository {
        private final Map<UUID, Project> values = new HashMap<>();
        private final Map<String, ProjectRole> roles = new HashMap<>();
        private final Map<UUID, ProjectEnvironment> environments = new HashMap<>();

        @Override
        public Project insert(Project project, String ownerUserId) {
            values.put(project.id(), project);
            roles.put(project.id() + ":" + ownerUserId, ProjectRole.OWNER);
            return project;
        }

        @Override
        public Optional<Project> find(UUID projectId) {
            return Optional.ofNullable(values.get(projectId));
        }

        @Override
        public Project update(Project project, long expectedVersion) {
            values.put(project.id(), project);
            return project;
        }

        @Override
        public void setMembership(UUID projectId, String userId, ProjectRole role) {
            roles.put(projectId + ":" + userId, role);
        }

        @Override
        public Optional<ProjectRole> role(UUID projectId, String userId) {
            return Optional.ofNullable(roles.get(projectId + ":" + userId));
        }

        @Override
        public ProjectEnvironment insertEnvironment(ProjectEnvironment environment) {
            environments.put(environment.id(), environment);
            return environment;
        }

        @Override
        public Optional<ProjectEnvironment> findEnvironment(UUID projectId, UUID environmentId) {
            return Optional.ofNullable(environments.get(environmentId))
                    .filter(value -> value.projectId().equals(projectId));
        }

        @Override
        public Optional<ProjectEnvironment> findEnvironmentByName(UUID projectId, String name) {
            return environments.values().stream()
                    .filter(value -> value.projectId().equals(projectId) && value.name().equals(name))
                    .findFirst();
        }

        @Override
        public ProjectEnvironment updateEnvironment(ProjectEnvironment environment) {
            environments.put(environment.id(), environment);
            return environment;
        }
    }

    private static final class InMemoryPolicies implements CapturePolicyRepository {
        private final List<CapturePolicyVersion> values = new ArrayList<>();

        @Override
        public long nextVersion(UUID projectId) {
            return values.stream().filter(value -> value.projectId().equals(projectId)).count() + 1;
        }

        @Override
        public void insert(CapturePolicyVersion policy) {
            values.add(policy);
        }

        @Override
        public Optional<CapturePolicyVersion> current(UUID projectId) {
            return values.stream()
                    .filter(value -> value.projectId().equals(projectId))
                    .max(java.util.Comparator.comparingLong(CapturePolicyVersion::version));
        }
    }
}
