package io.springagentops.security.internal;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.security.ProjectSlugDirectory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC-backed Project slug directory with one-to-one links. */
public final class JdbcProjectSlugDirectory implements ProjectSlugDirectory {

    private static final java.util.regex.Pattern SLUG =
            java.util.regex.Pattern.compile("^[a-z0-9][a-z0-9-]{0,127}$");

    private final JdbcTemplate jdbc;

    public JdbcProjectSlugDirectory(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public Optional<UUID> resolve(String slug) {
        if (!valid(slug)) {
            return Optional.empty();
        }
        List<UUID> values = jdbc.query(
                "SELECT project_id FROM security_project_slug WHERE project_slug = ?",
                (result, row) -> JdbcSecurityIds.uuid(result.getBytes(1)),
                slug);
        return values.stream().findFirst();
    }

    @Override
    public Optional<String> slug(UUID projectId) {
        if (projectId == null) {
            return Optional.empty();
        }
        List<String> values = jdbc.query(
                "SELECT project_slug FROM security_project_slug WHERE project_id = ?",
                (result, row) -> result.getString(1),
                JdbcSecurityIds.bytes(projectId));
        return values.stream().findFirst();
    }

    @Override
    public void link(String slug, UUID projectId) {
        if (!valid(slug) || projectId == null) {
            throw new IllegalArgumentException("project slug and id are required");
        }
        Optional<UUID> existing = resolve(slug);
        if (existing.isPresent()) {
            if (!existing.orElseThrow().equals(projectId)) {
                throw new IllegalStateException("Project slug is already linked");
            }
            return;
        }
        try {
            jdbc.update(
                    "INSERT INTO security_project_slug (project_slug, project_id) VALUES (?, ?)",
                    slug,
                    JdbcSecurityIds.bytes(projectId));
        }
        catch (DuplicateKeyException conflict) {
            if (resolve(slug).filter(projectId::equals).isEmpty()) {
                throw new IllegalStateException("Project slug or id is already linked", conflict);
            }
        }
    }

    private static boolean valid(String slug) {
        return slug != null && SLUG.matcher(slug).matches();
    }
}
