package io.springagentops.security;

import java.time.Instant;
import java.util.UUID;

import javax.sql.DataSource;

import io.springagentops.security.internal.JdbcProjectRepository;
import io.springagentops.security.internal.JdbcProjectSlugDirectory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
final class MysqlProjectSlugDirectoryIntegrationTest {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");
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
    void resolvesBothDirectionsWithoutChangingThePublicSlug() {
        UUID projectId = UUID.randomUUID();
        Instant now = Instant.parse("2026-08-09T00:00:00Z");
        new JdbcProjectRepository(jdbc).insert(new Project(
                projectId,
                "default",
                "slug-integration-" + projectId,
                Project.State.ACTIVE,
                now,
                now,
                1), "local-quickstart");
        JdbcProjectSlugDirectory directory = new JdbcProjectSlugDirectory(jdbc);

        directory.link("project-alpha-" + projectId, projectId);

        String slug = "project-alpha-" + projectId;
        assertThat(directory.resolve(slug)).contains(projectId);
        assertThat(directory.slug(projectId)).contains(slug);
        assertThat(directory.resolve("missing-project")).isEmpty();
    }
}
