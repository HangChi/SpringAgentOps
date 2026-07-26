package io.springagentops.github;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.databind.json.JsonMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class GitHubWebhookControllerTest {
    private static final byte[] SECRET =
            "webhook-secret-at-least-thirty-two-bytes".getBytes(StandardCharsets.UTF_8);
    private static final byte[] BODY = """
            {"action":"created","installation":{"id":991,
             "account":{"node_id":"U_owner","login":"octo-org"},
             "permissions":{"pull_requests":"read","checks":"write"},
             "repository_selection":"selected"},"sender":{"id":7}}
            """.getBytes(StandardCharsets.UTF_8);

    @Test
    void passesRawBytesAndHeadersToTheTrustBoundaryAndReturnsQuickAcceptedResponse() throws Exception {
        AtomicInteger writes = new AtomicInteger();
        GitHubWebhookStore store = delivery -> {
            writes.incrementAndGet();
            return GitHubWebhookStore.SaveResult.SAVED;
        };
        GitHubWebhookVerifier verifier = new GitHubWebhookVerifier(
                GitHubWebhookControllerTest::secrets);
        GitHubWebhookController controller = new GitHubWebhookController(receiver(store, verifier),
                GitHubAppProperties.defaults());
        MockMvc http = standaloneSetup(controller)
                .setControllerAdvice(new GitHubProblemHandler()).build();

        http.perform(post("/api/v1/github/webhooks")
                        .contentType("application/json")
                        .header("X-GitHub-Delivery", "delivery-http-1")
                        .header("X-GitHub-Event", "installation")
                        .header("X-Hub-Signature-256", signature(BODY))
                        .content(BODY))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.deliveryId").value("delivery-http-1"));
        org.assertj.core.api.Assertions.assertThat(writes).hasValue(1);
    }

    @Test
    void invalidSignatureProducesProblemJsonAndZeroWrites() throws Exception {
        AtomicInteger writes = new AtomicInteger();
        GitHubWebhookController controller = new GitHubWebhookController(
                receiver(delivery -> {
                    writes.incrementAndGet();
                    return GitHubWebhookStore.SaveResult.SAVED;
                }, new GitHubWebhookVerifier(GitHubWebhookControllerTest::secrets)),
                GitHubAppProperties.defaults());
        MockMvc http = standaloneSetup(controller)
                .setControllerAdvice(new GitHubProblemHandler()).build();

        http.perform(post("/api/v1/github/webhooks").contentType("application/json")
                        .header("X-GitHub-Delivery", "delivery-http-2")
                        .header("X-GitHub-Event", "installation")
                        .header("X-Hub-Signature-256", "sha256=" + "0".repeat(64))
                        .content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_SIGNATURE"));
        org.assertj.core.api.Assertions.assertThat(writes).hasValue(0);
    }

    private static GitHubWebhookReceiver receiver(
            GitHubWebhookStore store, GitHubWebhookVerifier verifier) {
        return new GitHubWebhookReceiver(JsonMapper.builder().build(), verifier, store,
                GitHubAppManifest.defaults(), GitHubAppProperties.defaults(),
                GitHubWebhookRateLimiter.allowAll(), new SimpleMeterRegistry(),
                Clock.fixed(Instant.parse("2026-07-26T03:00:00Z"), ZoneOffset.UTC));
    }

    private static GitHubWebhookSecretProvider.SecretSet secrets() {
        return new GitHubWebhookSecretProvider.SecretSet(
                new GitHubWebhookSecretProvider.Secret("active-v1", SECRET), Optional.empty());
    }

    private static String signature(byte[] body) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
            return "sha256=" + HexFormat.of().formatHex(hmac.doFinal(body));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
