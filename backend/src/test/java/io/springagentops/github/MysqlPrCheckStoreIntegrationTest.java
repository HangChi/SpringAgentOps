package io.springagentops.github;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.json.JsonMapper;
import io.springagentops.github.internal.JdbcPrCheckStore;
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

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
final class MysqlPrCheckStoreIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-07-26T05:00:00Z");

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("test").withUsername("test").withPassword("test");

    private static JdbcTemplate jdbc;
    private static JdbcPrCheckStore store;

    @BeforeAll
    static void migrate() {
        DataSource dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway flyway = Flyway.configure().dataSource(dataSource)
                .locations("classpath:db/migration").load();
        flyway.migrate();
        jdbc = new JdbcTemplate(dataSource);
        store = new JdbcPrCheckStore(jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                JsonMapper.builder().findAndAddModules().build());
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("10");
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM pr_check_delivery");
        jdbc.update("DELETE FROM pr_check_execution");
        jdbc.update("DELETE FROM pr_check_configuration");
    }

    @Test
    void configurationExecutionAndStoredExternalIdsSurviveStoreRecreation() {
        PrCheckConfiguration configuration = configuration();
        store.saveConfiguration(configuration);

        PrCheckExecution execution = store.reserve(configuration, "delivery-1",
                "octo-org/repo", 42, "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                false, NOW).execution();
        UUID evaluationId = UUID.randomUUID();
        store.save(execution.withCheckRun(501, NOW).withEvaluation(evaluationId, NOW));

        JdbcPrCheckStore recovered = new JdbcPrCheckStore(jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(
                        jdbc.getDataSource())), JsonMapper.builder().build());
        PrCheckExecution stored = recovered.get(execution.id()).orElseThrow();

        assertThat(stored.checkRunId()).isEqualTo(501);
        assertThat(stored.evaluationRunId()).isEqualTo(evaluationId);
        assertThat(recovered.configuration("R_repo").orElseThrow().includePaths())
                .containsExactly("backend/**");
    }

    @Test
    void duplicateDeliveryAndExecutionConvergeWhileRerequestIncrementsAttempt() {
        PrCheckConfiguration configuration = configuration();
        store.saveConfiguration(configuration);

        PrCheckStore.Reservation first = store.reserve(configuration, "delivery-1",
                "octo-org/repo", 42, "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                false, NOW);
        PrCheckStore.Reservation deliveryDuplicate = store.reserve(configuration, "delivery-1",
                "octo-org/repo", 42, "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                false, NOW);
        PrCheckStore.Reservation executionDuplicate = store.reserve(configuration, "delivery-2",
                "octo-org/repo", 42, "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                false, NOW);
        PrCheckStore.Reservation rerequest = store.reserve(configuration, "delivery-3",
                "octo-org/repo", 42, "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                true, NOW);

        assertThat(deliveryDuplicate.execution().id()).isEqualTo(first.execution().id());
        assertThat(executionDuplicate.execution().id()).isEqualTo(first.execution().id());
        assertThat(rerequest.execution().attempt()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pr_check_execution", Integer.class))
                .isEqualTo(2);
    }

    private static PrCheckConfiguration configuration() {
        return new PrCheckConfiguration(
                UUID.fromString("00000000-0000-0000-0000-000000000013"),
                "project-a", "R_repo",
                UUID.fromString("00000000-0000-0000-0000-000000000008"),
                "regression", "main", List.of("backend/**"), List.of("backend/generated/**"),
                "stable", UUID.fromString("00000000-0000-0000-0000-000000000011"),
                4L, true, 7L);
    }
}
