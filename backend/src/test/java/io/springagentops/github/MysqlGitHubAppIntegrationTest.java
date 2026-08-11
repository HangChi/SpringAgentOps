package io.springagentops.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.springagentops.github.internal.GitHubOutboxWorker;
import io.springagentops.github.internal.JdbcGitHubAuditPort;
import io.springagentops.github.internal.JdbcGitHubRepositoryManagement;
import io.springagentops.github.internal.JdbcGitHubWebhookStore;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
final class MysqlGitHubAppIntegrationTest {
    private static final byte[] SECRET =
            "012-foundation-webhook-secret".getBytes(StandardCharsets.UTF_8);
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules().build();
    private static final MutableClock CLOCK =
            new MutableClock(Instant.parse("2026-07-26T04:00:00Z"));

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("test")
            .withUsername("test")
            .withPassword("test");

    private static JdbcTemplate jdbc;
    private static TransactionTemplate transactions;

    @BeforeAll
    static void migrate() {
        DataSource dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway flyway = Flyway.configure().dataSource(dataSource)
                .locations("classpath:db/migration").load();
        flyway.migrate();
        jdbc = new JdbcTemplate(dataSource);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("12");
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM github_audit_event");
        jdbc.update("DELETE FROM github_outbox");
        jdbc.update("DELETE FROM github_webhook_inbox");
        jdbc.update("DELETE FROM github_webhook_delivery");
        jdbc.update("DELETE FROM github_repository_binding");
        jdbc.update("DELETE FROM github_repository");
        jdbc.update("DELETE FROM github_installation");
        CLOCK.set(Instant.parse("2026-07-26T04:00:00Z"));
    }

    @Test
    void acceptedDeliveryAtomicallyCreatesInstallationInboxAndOutbox() {
        JdbcGitHubWebhookStore store = store();
        GitHubWebhookReceiver receiver = receiver(store);

        GitHubWebhookReceiver.Receipt receipt = send(receiver, "delivery-install",
                "installation", installation("created"));

        assertThat(receipt.status()).isEqualTo(GitHubWebhookReceiver.Status.ACCEPTED);
        assertThat(count("github_webhook_delivery")).isEqualTo(1);
        assertThat(count("github_webhook_inbox")).isEqualTo(1);
        assertThat(count("github_outbox")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT state_name FROM github_installation "
                + "WHERE installation_id=991", String.class)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT state_name FROM github_repository "
                + "WHERE repository_node_id='R_repo'", String.class)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT matched_secret_version FROM github_webhook_delivery "
                + "WHERE delivery_id='delivery-install'", String.class)).isEqualTo("active-v1");
    }

    @Test
    void concurrentDuplicateDeliveryCreatesOnlyOneBusinessEvent() throws Exception {
        JdbcGitHubWebhookStore store = store();
        GitHubWebhookReceiver receiver = receiver(store);
        byte[] body = installation("created");
        var requests = new ArrayList<Callable<GitHubWebhookReceiver.Status>>();
        for (int index = 0; index < 12; index++) {
            requests.add(() -> send(receiver, "delivery-race", "installation", body).status());
        }

        try (var pool = Executors.newFixedThreadPool(6)) {
            List<GitHubWebhookReceiver.Status> statuses = pool.invokeAll(requests).stream()
                    .map(future -> {
                        try {
                            return future.get();
                        } catch (Exception exception) {
                            throw new IllegalStateException(exception);
                        }
                    }).toList();
            assertThat(statuses).containsExactlyInAnyOrderElementsOf(
                    java.util.stream.Stream.concat(
                            java.util.stream.Stream.of(GitHubWebhookReceiver.Status.ACCEPTED),
                            java.util.stream.Stream.generate(
                                    () -> GitHubWebhookReceiver.Status.DUPLICATE).limit(11)).toList());
        }
        assertThat(count("github_webhook_delivery")).isEqualTo(1);
        assertThat(count("github_outbox")).isEqualTo(1);
    }

    @Test
    void repositoryRemovalDisablesBindingAndBlocksTokenScope() {
        JdbcGitHubWebhookStore store = store();
        GitHubWebhookReceiver receiver = receiver(store);
        send(receiver, "delivery-install", "installation", installation("created"));
        send(receiver, "delivery-added", "installation_repositories", repositories("added"));
        var management = management();

        GitHubRepositoryManagement.Binding binding =
                management.bind("project-a", "maintainer", "R_repo", 991L);
        assertThat(binding.state()).isEqualTo(GitHubRepositoryManagement.BindingState.ACTIVE);
        assertThat(management.tokenScope("project-a", "R_repo").repositoryId()).isEqualTo(101L);

        send(receiver, "delivery-removed", "installation_repositories", repositories("removed"));

        assertThat(management.get("project-a", "R_repo").orElseThrow().state())
                .isEqualTo(GitHubRepositoryManagement.BindingState.DISABLED);
        assertThatThrownBy(() -> management.tokenScope("project-a", "R_repo"))
                .isInstanceOf(GitHubAppException.class)
                .extracting("status", "code")
                .containsExactly(409, "REPOSITORY_INACTIVE");
    }

    @Test
    void activeRepositoryBindingIsUniqueAcrossProjectsAndAuditedWithoutSecrets() {
        GitHubWebhookReceiver receiver = receiver(store());
        send(receiver, "delivery-install", "installation", installation("created"));
        send(receiver, "delivery-added", "installation_repositories", repositories("added"));
        var management = management();

        management.bind("project-a", "maintainer-a", "R_repo", 991L);

        assertThatThrownBy(() ->
                management.bind("project-b", "maintainer-b", "R_repo", 991L))
                .isInstanceOf(GitHubAppException.class)
                .extracting("status", "code")
                .containsExactly(409, "REPOSITORY_ALREADY_BOUND");
        String audit = jdbc.queryForObject("SELECT summary_json FROM github_audit_event",
                String.class);
        assertThat(audit).contains("R_repo", "991")
                .doesNotContain(new String(SECRET, StandardCharsets.UTF_8), "ghs_");
    }

    @Test
    void failedOutboxPublishIsRetriedAndPublishedOnceByDeliveryKey() {
        GitHubWebhookReceiver receiver = receiver(store());
        send(receiver, "delivery-install", "installation", installation("created"));
        List<String> published = new ArrayList<>();
        int[] calls = {0};
        GitHubEventPublisher publisher = (event, idempotencyKey) -> {
            calls[0]++;
            if (calls[0] == 1) throw new IllegalStateException("simulated crash");
            if (!published.contains(idempotencyKey)) published.add(idempotencyKey);
        };
        var worker = new GitHubOutboxWorker(jdbc, transactions, JSON, CLOCK, publisher,
                GitHubAppProperties.defaults());

        assertThat(worker.runOnce(10)).isZero();
        CLOCK.set(CLOCK.instant().plusSeconds(3));
        assertThat(worker.runOnce(10)).isEqualTo(1);
        assertThat(worker.runOnce(10)).isZero();

        assertThat(published).containsExactly("delivery-install");
        assertThat(jdbc.queryForObject("SELECT status_name FROM github_outbox",
                String.class)).isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("SELECT attempt_count FROM github_outbox",
                Integer.class)).isEqualTo(2);
    }

    @Test
    void deliveryRetentionDeletesOnlyExpiredTerminalRows() {
        JdbcGitHubWebhookStore store = store();
        GitHubWebhookReceiver receiver = receiver(store);
        send(receiver, "delivery-old", "installation", installation("created"));
        jdbc.update("UPDATE github_webhook_delivery SET expires_at=?",
                Timestamp.from(CLOCK.instant().minusSeconds(1)));
        jdbc.update("UPDATE github_outbox SET status_name='PUBLISHED'");
        jdbc.update("UPDATE github_webhook_inbox SET status_name='PUBLISHED'");

        assertThat(store.purgeExpired(100)).isEqualTo(1);
        assertThat(count("github_webhook_delivery")).isZero();
    }

    private static JdbcGitHubWebhookStore store() {
        return new JdbcGitHubWebhookStore(jdbc, transactions, JSON, CLOCK);
    }

    private static JdbcGitHubRepositoryManagement management() {
        return new JdbcGitHubRepositoryManagement(jdbc, transactions, CLOCK,
                new JdbcGitHubAuditPort(jdbc));
    }

    private static GitHubWebhookReceiver receiver(GitHubWebhookStore store) {
        GitHubWebhookSecretProvider secrets = () -> new GitHubWebhookSecretProvider.SecretSet(
                new GitHubWebhookSecretProvider.Secret("active-v1", SECRET), Optional.empty());
        return new GitHubWebhookReceiver(JSON, new GitHubWebhookVerifier(secrets), store,
                GitHubAppManifest.defaults(), GitHubAppProperties.defaults(),
                GitHubWebhookRateLimiter.allowAll(), new SimpleMeterRegistry(), CLOCK);
    }

    private static GitHubWebhookReceiver.Receipt send(GitHubWebhookReceiver receiver,
                                                      String delivery, String event, byte[] body) {
        return receiver.receive(new GitHubWebhookReceiver.Request("application/json", delivery,
                event, signature(body), body, "127.0.0.1"));
    }

    private static byte[] installation(String action) {
        return ("""
                {
                  "action":"%s",
                  "installation":{
                    "id":991,
                    "account":{"login":"octo-org","id":7,"node_id":"O_org"},
                    "repository_selection":"selected",
                    "permissions":{"metadata":"read","pull_requests":"read","checks":"write"}
                  },
                  "repositories":[
                    {"id":101,"node_id":"R_repo","full_name":"octo-org/demo"}
                  ],
                  "sender":{"id":42}
                }
                """.formatted(action)).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] repositories(String action) {
        String added = "added".equals(action) ? repository() : "";
        String removed = "removed".equals(action) ? repository() : "";
        return ("""
                {
                  "action":"%s",
                  "installation":{"id":991},
                  "repositories_added":[%s],
                  "repositories_removed":[%s],
                  "sender":{"id":42}
                }
                """.formatted(action, added, removed)).getBytes(StandardCharsets.UTF_8);
    }

    private static String repository() {
        return "{\"id\":101,\"node_id\":\"R_repo\",\"full_name\":\"octo-org/demo\"}";
    }

    private static String signature(byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
            return "sha256=" + java.util.HexFormat.of().formatHex(mac.doFinal(body));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private static final class MutableClock extends Clock {
        private volatile Instant value;

        private MutableClock(Instant value) {
            this.value = value;
        }

        void set(Instant value) {
            this.value = value;
        }

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return value; }
    }
}
