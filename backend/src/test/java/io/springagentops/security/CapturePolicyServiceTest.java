package io.springagentops.security;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.ingestion.RedactionPolicyPort;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class CapturePolicyServiceTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void absentPolicyFailsClosedBeforePersistence() throws Exception {
        CapturePolicyService service = service(new MemoryPolicies());

        assertThat(service.redact(
                UUID.randomUUID().toString(),
                json.readTree("{\"prompt\":\"secret\"}")))
                .isInstanceOf(RedactionPolicyPort.Rejected.class);
    }

    @Test
    void disabledPolicyAcceptsMetadataOnlyAndRejectsCapturedContent() throws Exception {
        MemoryPolicies policies = new MemoryPolicies();
        CapturePolicyService service = service(policies);
        UUID projectId = UUID.randomUUID();
        ProjectPrincipal owner = new ProjectPrincipal("owner", projectId, ProjectRole.OWNER);
        service.publish(owner, false, List.of(), List.of());

        JsonNode metadataOnly = json.readTree("""
                {"spans":[{"input":{"state":"NOT_CAPTURED"},
                "output":{"state":"NOT_CAPTURED"}}]}
                """);
        JsonNode captured = json.readTree("""
                {"spans":[{"input":{"state":"CAPTURED","mediaType":"text/plain",
                "value":"secret"},"output":{"state":"NOT_CAPTURED"}}]}
                """);

        assertThat(service.redact(projectId.toString(), metadataOnly))
                .isInstanceOf(RedactionPolicyPort.Redacted.class);
        assertThat(service.redact(projectId.toString(), captured))
                .isInstanceOf(RedactionPolicyPort.Rejected.class);
    }

    @Test
    void versionedPolicyRedactsFixedKeysAndSafeRegexBeforeReturningTrace() throws Exception {
        MemoryPolicies policies = new MemoryPolicies();
        CapturePolicyService service = service(policies);
        UUID projectId = UUID.randomUUID();
        ProjectPrincipal maintainer =
                new ProjectPrincipal("maintainer", projectId, ProjectRole.MAINTAINER);

        CapturePolicyVersion version = service.publish(
                maintainer,
                true,
                List.of("password", "authorization"),
                List.of("sk-[A-Za-z0-9]{8,}"));
        JsonNode input = json.readTree("""
                {"password":"clear","nested":{"authorization":"Bearer token",
                "message":"call sk-123456789 now"}}
                """);
        RedactionPolicyPort.Redacted result = (RedactionPolicyPort.Redacted)
                service.redact(projectId.toString(), input);

        assertThat(version.version()).isEqualTo(1);
        assertThat(result.trace().toString()).doesNotContain(
                "clear", "Bearer token", "sk-123456789");
        assertThat(input.toString()).contains("clear");
    }

    @Test
    void unsafeOrInvalidRegexIsRejectedAtPublishTime() {
        CapturePolicyService service = service(new MemoryPolicies());
        UUID projectId = UUID.randomUUID();
        ProjectPrincipal maintainer =
                new ProjectPrincipal("maintainer", projectId, ProjectRole.MAINTAINER);

        assertThatThrownBy(() ->
                service.publish(maintainer, true, List.of(), List.of("(a+)+$")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private CapturePolicyService service(CapturePolicyRepository policies) {
        return new CapturePolicyService(
                policies,
                ignored -> {
                },
                Clock.fixed(Instant.parse("2026-07-26T00:00:00Z"), ZoneOffset.UTC));
    }

    private static final class MemoryPolicies implements CapturePolicyRepository {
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
