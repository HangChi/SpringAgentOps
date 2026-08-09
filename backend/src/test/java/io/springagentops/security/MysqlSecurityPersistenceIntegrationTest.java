package io.springagentops.security;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.springagentops.github.PrCheckConfiguration;
import io.springagentops.github.internal.JdbcPrCheckStore;
import io.springagentops.security.internal.JdbcApiKeyRepository;
import io.springagentops.security.internal.JdbcCapturePolicyRepository;
import io.springagentops.security.internal.JdbcGitHubDeliveryRetentionCleaner;
import io.springagentops.security.internal.JdbcProjectRepository;
import io.springagentops.security.internal.JdbcSecurityAuditPort;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
final class MysqlSecurityPersistenceIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-07-26T00:00:00Z"), ZoneOffset.UTC);
    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DataSource dataSource = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway flyway = Flyway.configure().dataSource(dataSource).load();
        flyway.migrate();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("12");
        jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void defaultOrganizationAndProjectLifecyclePersistWithProjectScopedMembership() {
        JdbcProjectRepository projects = new JdbcProjectRepository(jdbc);
        Instant now = CLOCK.instant();
        Project project = new Project(
                UUID.randomUUID(), "default", "payments-" + UUID.randomUUID(),
                Project.State.ACTIVE, now, now, 1);

        projects.insert(project, "alice");
        projects.setMembership(project.id(), "bob", ProjectRole.VIEWER);
        ProjectEnvironment environment = new ProjectEnvironment(
                UUID.randomUUID(), project.id(), "production", now, false);
        projects.insertEnvironment(environment);
        ProjectEnvironment archived = new ProjectEnvironment(
                environment.id(), project.id(), "prod", now, true);
        projects.updateEnvironment(archived);

        assertThat(projects.find(project.id())).contains(project);
        assertThat(projects.findEnvironment(project.id(), environment.id())).contains(archived);
        assertThat(projects.findEnvironment(UUID.randomUUID(), environment.id())).isEmpty();
        assertThat(projects.role(project.id(), "alice")).contains(ProjectRole.OWNER);
        assertThat(projects.role(project.id(), "bob")).contains(ProjectRole.VIEWER);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM security_organization WHERE organization_id = 'default'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void apiKeyHashAndCapturePolicyVersionsRoundTripWithoutRawSecrets() {
        JdbcApiKeyRepository keys = new JdbcApiKeyRepository(jdbc);
        ApiKeyService apiKeys = new ApiKeyService(
                keys,
                new TestPepperProvider(),
                new SecureRandom(),
                CLOCK,
                new JdbcSecurityAuditPort(jdbc));
        UUID projectId = existingProject();
        ProjectPrincipal owner = new ProjectPrincipal("owner-" + UUID.randomUUID(),
                projectId, ProjectRole.OWNER);

        CreatedApiKey created = apiKeys.create(owner, "integration", null);
        assertThat(apiKeys.authenticate(created.rawValue())).isPresent();
        assertThat(jdbc.queryForObject(
                "SELECT CONCAT(prefix_value, hash_value, salt_value) "
                        + "FROM security_api_key WHERE internal_id = ?",
                String.class, bytes(created.id())))
                .doesNotContain(created.rawValue());

        JdbcCapturePolicyRepository policies =
                new JdbcCapturePolicyRepository(jdbc, new ObjectMapper());
        CapturePolicyVersion policy = new CapturePolicyVersion(
                UUID.randomUUID(), projectId, policies.nextVersion(projectId), true,
                java.util.List.of("authorization"), java.util.List.of("sk-[A-Za-z0-9]+"),
                CLOCK.instant(), owner.userId());
        policies.insert(policy);

        assertThat(policies.current(projectId)).contains(policy);
    }

    @Test
    void applicationAuditBoundaryPersistsOnlySafeAppendRecords() {
        JdbcSecurityAuditPort audit = new JdbcSecurityAuditPort(jdbc);
        UUID id = UUID.randomUUID();
        audit.append(new AuditEvent(
                id, "security-test", CLOCK.instant(), null,
                "PROJECT_CREATED", "target", AuditSummary.digest(Map.of("state", "created"))));

        assertThat(jdbc.queryForObject(
                "SELECT summary_digest FROM security_audit_record WHERE internal_id = ?",
                String.class, bytes(id)))
                .matches("sha256:[0-9a-f]{64}");
        assertThat(java.util.Arrays.stream(AuditPort.class.getDeclaredMethods())
                .map(java.lang.reflect.Method::getName))
                .containsExactly("append");
    }

    @Test
    void githubDeliveryRetentionIsBoundedAndCannotCrossProject() {
        TransactionTemplate transactions = new TransactionTemplate(
                new DataSourceTransactionManager(jdbc.getDataSource()));
        JdbcPrCheckStore store =
                new JdbcPrCheckStore(jdbc, transactions, JsonMapper.builder().build());
        String projectA = UUID.randomUUID().toString();
        String projectB = UUID.randomUUID().toString();
        reserveDelivery(store, projectA, "repo-a-" + UUID.randomUUID(), "delivery-a");
        reserveDelivery(store, projectB, "repo-b-" + UUID.randomUUID(), "delivery-b");
        JdbcGitHubDeliveryRetentionCleaner cleaner =
                new JdbcGitHubDeliveryRetentionCleaner(jdbc, transactions);
        assertThat(deliveryCount(projectA)).isEqualTo(1);
        assertThat(deliveryCount(projectB)).isEqualTo(1);

        RetentionCleanupResult result = cleaner.clean(
                projectA, CLOCK.instant().plusSeconds(1), 1);

        assertThat(result).isEqualTo(new RetentionCleanupResult(1, 1, 0));
        assertThat(deliveryCount(projectA)).isZero();
        assertThat(deliveryCount(projectB)).isEqualTo(1);
    }

    private static UUID existingProject() {
        JdbcProjectRepository projects = new JdbcProjectRepository(jdbc);
        Instant now = CLOCK.instant();
        Project project = new Project(
                UUID.randomUUID(), "default", "key-project-" + UUID.randomUUID(),
                Project.State.ACTIVE, now, now, 1);
        projects.insert(project, "owner");
        return project.id();
    }

    private static void reserveDelivery(
            JdbcPrCheckStore store, String projectId, String repository, String deliveryId) {
        PrCheckConfiguration configuration = new PrCheckConfiguration(
                UUID.randomUUID(),
                projectId,
                repository,
                UUID.randomUUID(),
                "security",
                "main",
                java.util.List.of(),
                java.util.List.of(),
                "stable",
                UUID.randomUUID(),
                1,
                true,
                1);
        store.saveConfiguration(configuration);
        store.reserve(
                configuration,
                deliveryId,
                "security/" + repository,
                1,
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                false,
                CLOCK.instant());
    }

    private static int deliveryCount(String projectId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM pr_check_delivery d "
                        + "JOIN pr_check_execution e ON e.internal_id = d.execution_id "
                        + "WHERE e.project_id = ?",
                Integer.class,
                projectId);
    }

    private static byte[] bytes(UUID value) {
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(16);
        buffer.putLong(value.getMostSignificantBits());
        buffer.putLong(value.getLeastSignificantBits());
        return buffer.array();
    }

    private static final class TestPepperProvider implements ApiKeyPepperProvider {
        @Override
        public Pepper current() {
            return new Pepper("integration-v1", "integration-pepper".toCharArray());
        }

        @Override
        public char[] resolve(String reference) {
            return "integration-v1".equals(reference)
                    ? "integration-pepper".toCharArray()
                    : null;
        }
    }
}
