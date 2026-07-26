package io.springagentops.security;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class OidcBootstrapPolicyTest {

    @Test
    void onlyAnExplicitlyAllowlistedIdentityCanBootstrapAndOnlyOnce() {
        List<AuditEvent> audit = new ArrayList<>();
        OidcBootstrapPolicy policy = new OidcBootstrapPolicy(
                List.of("oidc-subject-123"),
                List.of("owner@example.com"),
                audit::add,
                Clock.fixed(Instant.parse("2026-07-26T00:00:00Z"), ZoneOffset.UTC));

        assertThat(policy.consume("unknown", "owner@example.com")).isTrue();
        assertThat(policy.consume("oidc-subject-123", "other@example.com")).isFalse();
        assertThat(audit).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("BOOTSTRAP_CONSUMED");
            assertThat(event.summary()).matches("sha256:[0-9a-f]{64}");
        });
    }

    @Test
    void emptyOrNonmatchingAllowlistFailsClosed() {
        OidcBootstrapPolicy empty = new OidcBootstrapPolicy(
                List.of(), List.of(), ignored -> {
                }, Clock.systemUTC());

        assertThat(empty.consume("subject", "user@example.com")).isFalse();
        assertThat(new OidcBootstrapPolicy(
                List.of("expected"), List.of("expected@example.com"), ignored -> {
                }, Clock.systemUTC()).consume("other", "other@example.com")).isFalse();
    }
}
