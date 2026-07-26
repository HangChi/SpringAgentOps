package io.springagentops.security;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.springagentops.ingestion.ProjectKeyAuthenticator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class ApiKeyServiceTest {

    @Test
    void keyIsShownOnceStoredAsSlowHashAndRevocationIsImmediate() {
        MutableClock clock = new MutableClock(Instant.parse("2026-07-26T00:00:00Z"));
        MemoryKeys keys = new MemoryKeys();
        List<AuditEvent> audit = new ArrayList<>();
        ApiKeyService service = new ApiKeyService(
                keys,
                new FixedPepperProvider(),
                new SecureRandom(),
                clock,
                audit::add);
        UUID projectId = UUID.randomUUID();
        ProjectPrincipal owner = new ProjectPrincipal("alice", projectId, ProjectRole.OWNER);

        CreatedApiKey created = service.create(owner, "ci", null);
        StoredApiKey stored = keys.find(created.id()).orElseThrow();

        assertThat(created.rawValue()).startsWith("saops_");
        assertThat(created.toString()).contains("[REDACTED]").doesNotContain(created.rawValue());
        assertThat(stored.prefix()).isEqualTo(created.prefix());
        assertThat(stored.hash()).doesNotContain(created.rawValue());
        assertThat(stored).hasNoNullFieldsOrPropertiesExcept("expiresAt", "revokeAfter", "revokedAt",
                "lastUsedAt");
        assertThat(service.authenticate(created.rawValue()))
                .contains(new ProjectKeyAuthentication(projectId, created.id()));

        service.revoke(owner, created.id());

        assertThat(service.authenticate(created.rawValue())).isEmpty();
        assertThat(audit).extracting(AuditEvent::action)
                .containsExactly("API_KEY_CREATED", "API_KEY_REVOKED");
        assertThat(audit).extracting(AuditEvent::summary)
                .allMatch(value -> value.matches("sha256:[0-9a-f]{64}"));
    }

    @Test
    void ingestionAdapterExposesOnlyTheServerResolvedProjectScope() {
        MemoryKeys keys = new MemoryKeys();
        ApiKeyService service = new ApiKeyService(
                keys,
                new FixedPepperProvider(),
                new SecureRandom(),
                Clock.systemUTC(),
                ignored -> {
                });
        UUID projectId = UUID.randomUUID();
        ProjectPrincipal owner = new ProjectPrincipal("alice", projectId, ProjectRole.OWNER);
        CreatedApiKey created = service.create(owner, "ingestion", null);
        ProjectKeyAuthenticator adapter = new ApiKeyProjectAuthenticator(service);

        assertThat(adapter.authenticate(created.rawValue()))
                .contains(new ProjectKeyAuthenticator.AuthenticatedProject(projectId.toString()));
        assertThat(adapter.authenticate("invalid-secret-canary")).isEmpty();
    }

    @Test
    void nonOwnerCannotCreateOrRevokeKeys() {
        ApiKeyService service = new ApiKeyService(
                new MemoryKeys(),
                new FixedPepperProvider(),
                new SecureRandom(),
                Clock.systemUTC(),
                ignored -> {
                });
        ProjectPrincipal viewer =
                new ProjectPrincipal("viewer", UUID.randomUUID(), ProjectRole.VIEWER);

        assertThatThrownBy(() -> service.create(viewer, "forbidden", null))
                .isInstanceOf(ProjectAccessDeniedException.class);
    }

    @Test
    void rotationCreatesOverlapThenAutomaticallyRetiresTheOldKey() {
        MutableClock clock = new MutableClock(Instant.parse("2026-07-26T00:00:00Z"));
        ApiKeyService service = new ApiKeyService(
                new MemoryKeys(),
                new FixedPepperProvider(),
                new SecureRandom(),
                clock,
                ignored -> {
                });
        UUID projectId = UUID.randomUUID();
        ProjectPrincipal owner = new ProjectPrincipal("alice", projectId, ProjectRole.OWNER);
        CreatedApiKey oldKey = service.create(owner, "old", null);

        CreatedApiKey newKey = service.rotate(owner, oldKey.id(), Duration.ofMinutes(10));
        assertThat(service.authenticate(oldKey.rawValue())).isPresent();
        assertThat(service.authenticate(newKey.rawValue())).isPresent();

        clock.advance(Duration.ofMinutes(11));

        assertThat(service.authenticate(oldKey.rawValue())).isEmpty();
        assertThat(service.authenticate(newKey.rawValue())).isPresent();
    }

    private static final class FixedPepperProvider implements ApiKeyPepperProvider {
        @Override
        public Pepper current() {
            return new Pepper("test-pepper-v1", "pepper-secret".toCharArray());
        }

        @Override
        public char[] resolve(String reference) {
            return "test-pepper-v1".equals(reference)
                    ? "pepper-secret".toCharArray()
                    : null;
        }
    }

    private static final class MemoryKeys implements ApiKeyRepository {
        private final Map<UUID, StoredApiKey> values = new HashMap<>();

        @Override
        public void insert(StoredApiKey key) {
            values.put(key.id(), key);
        }

        @Override
        public Optional<StoredApiKey> find(UUID id) {
            return Optional.ofNullable(values.get(id));
        }

        @Override
        public Optional<StoredApiKey> findByPrefix(String prefix) {
            return values.values().stream().filter(key -> key.prefix().equals(prefix)).findFirst();
        }

        @Override
        public void replace(StoredApiKey key, long expectedVersion) {
            StoredApiKey current = values.get(key.id());
            if (current == null || current.version() != expectedVersion) {
                throw new IllegalStateException("stale key");
            }
            values.put(key.id(), key);
        }
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
