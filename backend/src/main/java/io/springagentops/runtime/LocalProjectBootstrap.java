package io.springagentops.runtime;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import io.springagentops.security.CapturePolicyRepository;
import io.springagentops.security.CapturePolicyService;
import io.springagentops.security.ProjectManagement;
import io.springagentops.security.ProjectPrincipal;
import io.springagentops.security.ProjectRepository;
import io.springagentops.security.ProjectRole;
import io.springagentops.security.ProjectSlugDirectory;

/** Idempotently establishes the local Quick Start control-plane scope. */
public final class LocalProjectBootstrap {

    private static final String LOCAL_USER = "local-quickstart";
    private static final java.util.regex.Pattern SLUG =
            java.util.regex.Pattern.compile("^[a-z0-9][a-z0-9-]{0,127}$");

    private final ProjectManagement management;
    private final ProjectRepository projects;
    private final ProjectSlugDirectory slugs;
    private final CapturePolicyRepository policyRepository;
    private final CapturePolicyService capturePolicies;
    private final String projectSlug;
    private final String environment;

    public LocalProjectBootstrap(
            ProjectManagement management,
            ProjectRepository projects,
            ProjectSlugDirectory slugs,
            CapturePolicyRepository policyRepository,
            CapturePolicyService capturePolicies,
            String projectSlug,
            String environment) {
        this.management = Objects.requireNonNull(management, "management");
        this.projects = Objects.requireNonNull(projects, "projects");
        this.slugs = Objects.requireNonNull(slugs, "slugs");
        this.policyRepository = Objects.requireNonNull(policyRepository, "policyRepository");
        this.capturePolicies = Objects.requireNonNull(capturePolicies, "capturePolicies");
        this.projectSlug = requireSlug(projectSlug);
        this.environment = requireEnvironment(environment);
    }

    public void run() {
        UUID projectId = slugs.resolve(projectSlug).orElseGet(this::createProject);
        projects.setMembership(projectId, LOCAL_USER, ProjectRole.OWNER);
        ProjectPrincipal owner = new ProjectPrincipal(LOCAL_USER, projectId, ProjectRole.OWNER);
        if (projects.findEnvironmentByName(projectId, environment).isEmpty()) {
            management.createEnvironment(owner, projectId, environment);
        }
        if (policyRepository.current(projectId).isEmpty()) {
            capturePolicies.publish(owner, false, List.of(), List.of());
        }
    }

    private UUID createProject() {
        var project = management.bootstrapProject(
                "default", "SpringAgentOps Quick Start", LOCAL_USER);
        slugs.link(projectSlug, project.id());
        return project.id();
    }

    private static String requireSlug(String value) {
        if (value == null || !SLUG.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid local Project slug");
        }
        return value;
    }

    private static String requireEnvironment(String value) {
        if (value == null || value.isBlank() || value.length() > 128) {
            throw new IllegalArgumentException("invalid local Environment name");
        }
        return value;
    }
}
