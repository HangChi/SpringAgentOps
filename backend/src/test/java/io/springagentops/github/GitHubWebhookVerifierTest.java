package io.springagentops.github;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class GitHubWebhookVerifierTest {
    private static final byte[] OFFICIAL_SECRET =
            "It's a Secret to Everybody".getBytes(StandardCharsets.UTF_8);
    private static final byte[] OFFICIAL_PAYLOAD =
            "Hello, World!".getBytes(StandardCharsets.UTF_8);
    private static final String OFFICIAL_SIGNATURE =
            "sha256=757107ea0eb2509fc211221cce984b8a37570b6d7586c22c46f4379c8b043e17";

    @Test
    void verifiesGitHubsOfficialRawPayloadVector() {
        GitHubWebhookSecretProvider secrets = () -> new GitHubWebhookSecretProvider.SecretSet(
                new GitHubWebhookSecretProvider.Secret("active-v2", OFFICIAL_SECRET),
                Optional.empty());
        var verifier = new GitHubWebhookVerifier(secrets);

        assertThat(verifier.verify(OFFICIAL_PAYLOAD, OFFICIAL_SIGNATURE,
                Instant.parse("2026-07-26T04:00:00Z")))
                .contains("active-v2");
        assertThat(verifier.verify("Hello, World!\n".getBytes(StandardCharsets.UTF_8),
                OFFICIAL_SIGNATURE, Instant.parse("2026-07-26T04:00:00Z")))
                .isEmpty();
    }

    @Test
    void acceptsPreviousSecretOnlyInsideRotationWindow() {
        GitHubWebhookSecretProvider secrets = () -> new GitHubWebhookSecretProvider.SecretSet(
                new GitHubWebhookSecretProvider.Secret("active-v2",
                        "new-secret-at-least-32-bytes-long".getBytes(StandardCharsets.UTF_8)),
                Optional.of(new GitHubWebhookSecretProvider.PreviousSecret(
                        new GitHubWebhookSecretProvider.Secret("previous-v1", OFFICIAL_SECRET),
                        Instant.parse("2026-07-26T04:05:00Z"))));
        var verifier = new GitHubWebhookVerifier(secrets);

        assertThat(verifier.verify(OFFICIAL_PAYLOAD, OFFICIAL_SIGNATURE,
                Instant.parse("2026-07-26T04:04:59Z")))
                .contains("previous-v1");
        assertThat(verifier.verify(OFFICIAL_PAYLOAD, OFFICIAL_SIGNATURE,
                Instant.parse("2026-07-26T04:05:00Z")))
                .isEmpty();
    }

    @Test
    void rejectsMissingMalformedOrForgedSignatures() {
        GitHubWebhookSecretProvider secrets = () -> new GitHubWebhookSecretProvider.SecretSet(
                new GitHubWebhookSecretProvider.Secret("active-v2", OFFICIAL_SECRET),
                Optional.empty());
        var verifier = new GitHubWebhookVerifier(secrets);
        Instant now = Instant.parse("2026-07-26T04:00:00Z");

        assertThat(verifier.verify(OFFICIAL_PAYLOAD, null, now)).isEmpty();
        assertThat(verifier.verify(OFFICIAL_PAYLOAD, "sha1=757107", now)).isEmpty();
        assertThat(verifier.verify(OFFICIAL_PAYLOAD, "sha256=zzzz", now)).isEmpty();
        assertThat(verifier.verify(OFFICIAL_PAYLOAD,
                "sha256=657107ea0eb2509fc211221cce984b8a37570b6d7586c22c46f4379c8b043e17",
                now)).isEmpty();
    }
}
