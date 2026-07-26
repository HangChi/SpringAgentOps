package io.springagentops.security;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class AuditSummaryTest {

    @Test
    void auditUsesStableDigestAndNeverEmbedsSensitiveValues() {
        String secret = "secret-canary-do-not-leak";
        String first = AuditSummary.digest(Map.of("token", secret, "enabled", true));
        String second = AuditSummary.digest(Map.of("enabled", true, "token", secret));

        assertThat(first).isEqualTo(second);
        assertThat(first).matches("sha256:[0-9a-f]{64}");
        assertThat(first).doesNotContain(secret);
    }
}
