package io.springagentops.github;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.networknt.schema.InputFormat;
import com.networknt.schema.OutputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import static org.assertj.core.api.Assertions.assertThat;

final class GitHubAppContractTest {

    @Test
    void manifestContainsOnlyReviewedPermissionsEventsAndActions() throws Exception {
        Path manifest = root().resolve("specs/012-github-app/contracts/github-app-manifest.yaml");
        Map<?, ?> document = new Yaml().load(Files.readString(manifest));
        Map<?, ?> permissions = (Map<?, ?>) document.get("default_permissions");
        Map<?, ?> actions = (Map<?, ?>) document.get("x-springagentops-actions");

        assertThat(permissions).isEqualTo(Map.of(
                "metadata", "read", "pull_requests", "read", "checks", "write"));
        assertThat(document.get("default_events")).isEqualTo(
                java.util.List.of("installation", "installation_repositories",
                        "pull_request", "check_run"));
        assertThat(actions.keySet().stream().map(String::valueOf).toList())
                .containsExactlyInAnyOrder(
                "installation", "installation_repositories", "pull_request", "check_run");
        assertThat(Files.readString(manifest)).doesNotContain(
                "contents:", "administration:", "issues:");
    }

    @Test
    void safeInternalEventSchemaRejectsPayloadAndCredentialFields() throws Exception {
        Schema schema = schema("/contracts/012/github-event-accepted.schema.json");
        String event = """
                {"eventType":"github.event-accepted.v1","deliveryId":"delivery-1",
                 "event":"pull_request","action":"synchronize","installationId":991,
                 "repositories":[{"nodeId":"R_repo","databaseId":101,"fullName":"octo/repo"}],
                 "pullRequestNumber":42,"headSha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                 "baseSha":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","senderId":7,
                 "accountNodeId":"U_owner","accountLogin":"octo-org","permissions":{},
                 "repositorySelection":"selected","acceptedAt":"2026-07-26T03:00:00Z"}
                """;
        assertThat(schema.validate(event, InputFormat.JSON, OutputFormat.FLAG).isValid()).isTrue();
        assertThat(schema.validate(event.replace("\"acceptedAt\":",
                        "\"token\":\"ghs_secret\",\"acceptedAt\":"),
                InputFormat.JSON, OutputFormat.FLAG).isValid()).isFalse();
    }

    @Test
    void officialShapeFixturesAndOpenApiAreMachineReadable() throws Exception {
        JsonMapper json = JsonMapper.builder().build();
        Path fixtureDir = root().resolve("specs/012-github-app/contracts/fixtures");
        try (var files = Files.list(fixtureDir)) {
            for (Path fixture : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                JsonNode payload = json.readTree(Files.readAllBytes(fixture));
                assertThat(payload.isObject()).as(fixture.toString()).isTrue();
                assertThat(payload.path("action").isTextual()).isTrue();
                assertThat(payload.path("installation").path("id").canConvertToLong()).isTrue();
            }
        }
        Path openApi = root().resolve("specs/012-github-app/contracts/github-app.openapi.yaml");
        Object document = new Yaml().load(Files.readString(openApi));
        assertThat(document).isInstanceOf(Map.class);
        assertThat(Files.readString(openApi)).contains(
                "openapi: 3.1.1", "receiveGitHubWebhook", "bindGitHubRepository",
                "getGitHubRepositoryBinding", "unbindGitHubRepository",
                "X-Hub-Signature-256", "If-Match");
    }

    private Schema schema(String resource) throws Exception {
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertThat(input).isNotNull();
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(input);
        }
    }

    private static Path root() {
        String configured = System.getProperty("maven.multiModuleProjectDirectory");
        return configured == null ? Path.of("..").toAbsolutePath().normalize()
                : Path.of(configured);
    }
}
