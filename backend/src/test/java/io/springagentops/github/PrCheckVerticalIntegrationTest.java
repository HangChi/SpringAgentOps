package io.springagentops.github;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.springagentops.github.internal.HttpGitHubPrCheckClient;
import io.springagentops.github.internal.JdbcPrCheckStore;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.patch;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
final class PrCheckVerticalIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-07-26T05:00:00Z");
    private static final String HEAD = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("test").withUsername("test").withPassword("test");
    private static WireMockServer github;
    private static JdbcTemplate jdbc;
    private static JdbcPrCheckStore store;

    @BeforeAll
    static void start() {
        DataSource dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        store = new JdbcPrCheckStore(jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                JsonMapper.builder().findAndAddModules().build());
        github = new WireMockServer(wireMockConfig().dynamicPort());
        github.start();
    }

    @AfterEach
    void clean() {
        github.resetAll();
        jdbc.update("DELETE FROM pr_check_delivery");
        jdbc.update("DELETE FROM pr_check_execution");
        jdbc.update("DELETE FROM pr_check_configuration");
    }

    @AfterAll
    static void stop() {
        if (github != null) github.stop();
    }

    @Test
    void acceptedEventFiltersRunsPublishesSuccessAndDeduplicatesAgainstRealDatabase() {
        github.stubFor(get(urlEqualTo("/repos/octo-org/repo/pulls/42"))
                .willReturn(json(200, """
                        {"number":42,"draft":false,"changed_files":1,
                         "head":{"sha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                                 "repo":{"fork":false}},
                         "base":{"ref":"main"}}
                        """)));
        github.stubFor(get(urlEqualTo("/repos/octo-org/repo/pulls/42/files?per_page=100&page=1"))
                .willReturn(json(200, "[{\"filename\":\"backend/src/App.java\"}]")));
        github.stubFor(get(urlEqualTo("/repos/octo-org/repo/commits/" + HEAD
                        + "/check-runs?check_name=SpringAgentOps%20%2F%20regression"))
                .willReturn(json(200, "{\"check_runs\":[]}")));
        github.stubFor(post(urlEqualTo("/repos/octo-org/repo/check-runs"))
                .willReturn(json(201, "{\"id\":501}")));
        github.stubFor(patch(urlEqualTo("/repos/octo-org/repo/check-runs/501"))
                .willReturn(json(200, "{\"id\":501}")));
        PrCheckConfiguration configuration = configuration();
        store.saveConfiguration(configuration);
        HttpGitHubPrCheckClient provider = new HttpGitHubPrCheckClient(
                URI.create(github.baseUrl()), tokens(), JsonMapper.builder().build(),
                Duration.ofSeconds(2));
        UUID evaluationId = UUID.randomUUID();
        EvaluationCommandPort evaluations = new EvaluationCommandPort() {
            @Override public UUID start(Start command) { return evaluationId; }
            @Override public Result inspect(UUID runId, PrCheckConfiguration ignored) {
                return Result.passed("baseline=91%; candidate=95%", "https://report");
            }
            @Override public void cancel(String projectId, UUID runId) { }
        };
        PrCheckOrchestrator orchestrator = new PrCheckOrchestrator(
                store, provider, provider, evaluations, new PrCheckTriggerPolicy(),
                new PrCheckSummaryFormatter(), Clock.fixed(NOW, ZoneOffset.UTC), 3);
        GitHubEventAccepted first = event("delivery-e2e");

        PrCheckExecution running = orchestrator.handle(first).orElseThrow();
        PrCheckExecution duplicate = orchestrator.handle(first).orElseThrow();
        PrCheckExecution completed = orchestrator.refresh(running.id()).orElseThrow();

        assertThat(duplicate.id()).isEqualTo(running.id());
        assertThat(completed.conclusion()).isEqualTo(PrCheckExecution.Conclusion.SUCCESS);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pr_check_execution", Integer.class))
                .isEqualTo(1);
        github.verify(1, postRequestedFor(urlEqualTo("/repos/octo-org/repo/check-runs")));
    }

    private static PrCheckConfiguration configuration() {
        return new PrCheckConfiguration(
                UUID.fromString("00000000-0000-0000-0000-000000000013"),
                "project-a", "R_repo",
                UUID.fromString("00000000-0000-0000-0000-000000000008"),
                "regression", "main", List.of("backend/**"), List.of(),
                "stable", UUID.fromString("00000000-0000-0000-0000-000000000011"),
                4, true, 7);
    }

    private static GitHubEventAccepted event(String delivery) {
        return new GitHubEventAccepted(
                "github.event-accepted.v1", delivery, "pull_request", "synchronize",
                991, List.of(new GitHubEventAccepted.Repository(
                        "R_repo", 101, "octo-org/repo")),
                42L, HEAD, null, null, 7L, null, null, Map.of(), null, NOW);
    }

    private static GitHubInstallationTokenProvider tokens() {
        GitHubRepositoryManagement repositories = new GitHubRepositoryManagement() {
            @Override public Binding bind(String p, String a, String r, long i) {
                throw new UnsupportedOperationException();
            }
            @Override public Binding unbind(String p, String a, String r, long v) {
                throw new UnsupportedOperationException();
            }
            @Override public Optional<Binding> get(String p, String r) {
                return Optional.empty();
            }
            @Override public TokenScope tokenScope(String p, String r) {
                return new TokenScope("github.com", 991, "R_repo", 101, "project-a");
            }
        };
        GitHubInstallationTokenClient tokenClient = request ->
                new GitHubInstallationTokenClient.Response(
                        "ghs_test_secret", NOW.plus(Duration.ofHours(2)));
        return new GitHubInstallationTokenProvider(repositories, tokenClient,
                Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(5));
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder json(
            int status, String body) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/json")
                .withBody(body);
    }
}
