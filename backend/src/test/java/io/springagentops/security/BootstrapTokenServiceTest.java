package io.springagentops.security;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class BootstrapTokenServiceTest {

    @Test
    void explicitlyConfiguredLocalTokenCanSucceedOnlyOnceAndIsNeverAuditedRaw() {
        List<AuditEvent> events = new ArrayList<>();
        String rawToken = "bootstrap-secret-canary-123456789";
        BootstrapTokenService service = new BootstrapTokenService(
                rawToken,
                events::add,
                Clock.fixed(Instant.parse("2026-07-26T00:00:00Z"), ZoneOffset.UTC));

        assertThat(service.consume(rawToken, "local-admin")).isTrue();
        assertThat(service.consume(rawToken, "second-admin")).isFalse();
        assertThat(service.consume("wrong-token", "attacker")).isFalse();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().summary()).doesNotContain(rawToken);
    }

    @Test
    void absentConfigurationKeepsBootstrapClosed() {
        BootstrapTokenService service = new BootstrapTokenService(
                "", ignored -> {
                }, Clock.systemUTC());

        assertThat(service.consume("anything", "local-admin")).isFalse();
    }
}
