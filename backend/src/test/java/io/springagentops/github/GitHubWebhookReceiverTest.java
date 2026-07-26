package io.springagentops.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.databind.json.JsonMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

final class GitHubWebhookReceiverTest {
    private static final byte[] SECRET =
            "012-foundation-webhook-secret".getBytes(StandardCharsets.UTF_8);
    private static final Instant NOW = Instant.parse("2026-07-26T04:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DELIVERY = "6f8712a2-82d2-4d4b-9b31-631b18b02742";

    @Test
    void forgedSignatureNeverParsesOrWritesMalformedPayload() {
        var store = new MemoryStore();
        var receiver = receiver(store, 1024);
        byte[] malformed = "{not-json".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> receiver.receive(request("installation", malformed,
                        signature("different".getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOf(GitHubAppException.class)
                .extracting("status", "code")
                .containsExactly(401, "INVALID_WEBHOOK_SIGNATURE");
        assertThat(store.deliveries).isEmpty();
    }

    @Test
    void acceptedInstallationIsPersistedOnceAndDuplicateReturnsSuccess() {
        var store = new MemoryStore();
        var receiver = receiver(store, 4096);
        byte[] payload = installationPayload();
        GitHubWebhookReceiver.Request request =
                request("installation", payload, signature(payload));

        GitHubWebhookReceiver.Receipt first = receiver.receive(request);
        GitHubWebhookReceiver.Receipt duplicate = receiver.receive(request);

        assertThat(first.status()).isEqualTo(GitHubWebhookReceiver.Status.ACCEPTED);
        assertThat(duplicate.status()).isEqualTo(GitHubWebhookReceiver.Status.DUPLICATE);
        assertThat(store.deliveries).hasSize(1);
        GitHubWebhookStore.Delivery stored = store.deliveries.get(DELIVERY);
        assertThat(stored.payloadDigest()).isEqualTo(
                "6e1de5e47e8f12d2e46fab00175b1c22f0b3eb5244aaa042b354e84ef679b208");
        assertThat(stored.matchedSecretVersion()).isEqualTo("active-v1");
        assertThat(stored.event().summary().orElseThrow().installationId()).isEqualTo(991L);
        assertThat(stored.event().summary().orElseThrow().accountNodeId()).isEqualTo("O_org");
        assertThat(stored.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
    }

    @Test
    void rejectsOversizeAndWrongContentTypeBeforeAnyWrite() {
        var store = new MemoryStore();
        var receiver = receiver(store, 16);
        byte[] payload = installationPayload();

        assertThatThrownBy(() -> receiver.receive(request("installation", payload, signature(payload))))
                .isInstanceOf(GitHubAppException.class)
                .extracting("status", "code")
                .containsExactly(413, "WEBHOOK_BODY_TOO_LARGE");

        assertThatThrownBy(() -> receiver( new MemoryStore(), 4096).receive(
                        new GitHubWebhookReceiver.Request("text/plain", DELIVERY, "installation",
                                signature(payload), payload, "127.0.0.1")))
                .isInstanceOf(GitHubAppException.class)
                .extracting("status", "code")
                .containsExactly(415, "WEBHOOK_CONTENT_TYPE_REQUIRED");
        assertThat(store.deliveries).isEmpty();
    }

    @Test
    void validButUnapprovedEventOrActionIsIgnoredWithoutOutboxPayload() {
        var store = new MemoryStore();
        var receiver = receiver(store, 4096);
        byte[] unknownEvent = "{\"action\":\"created\"}".getBytes(StandardCharsets.UTF_8);
        byte[] unknownAction = installationPayload().clone();
        unknownAction = new String(unknownAction, StandardCharsets.UTF_8)
                .replace("\"created\"", "\"mystery\"").getBytes(StandardCharsets.UTF_8);

        assertThat(receiver.receive(request("push", unknownEvent, signature(unknownEvent))).status())
                .isEqualTo(GitHubWebhookReceiver.Status.IGNORED);
        GitHubWebhookReceiver.Request second = new GitHubWebhookReceiver.Request(
                "application/json", "delivery-two", "installation",
                signature(unknownAction), unknownAction, "127.0.0.1");
        assertThat(receiver.receive(second).status()).isEqualTo(GitHubWebhookReceiver.Status.IGNORED);
        assertThat(store.deliveries.values())
                .allSatisfy(delivery -> assertThat(delivery.event().summary()).isEmpty());
    }

    @Test
    void installationCreatedCarriesItsInitialRepositorySelectionIntoTheSafeSummary() {
        var store = new MemoryStore();
        var receiver = receiver(store, 4096);
        byte[] payload = """
                {
                  "action":"created",
                  "installation":{
                    "id":991,
                    "account":{"login":"octo-org","id":7,"node_id":"O_org"},
                    "repository_selection":"selected",
                    "permissions":{"metadata":"read","pull_requests":"read","checks":"write"}
                  },
                  "repositories":[
                    {"id":101,"node_id":"R_repo","full_name":"octo-org/repo"}
                  ],
                  "sender":{"id":42}
                }
                """.getBytes(StandardCharsets.UTF_8);

        receiver.receive(request("installation", payload, signature(payload)));

        assertThat(store.deliveries.get(DELIVERY).event().summary().orElseThrow().repositories())
                .singleElement()
                .extracting(GitHubEventAccepted.Repository::nodeId)
                .isEqualTo("R_repo");
    }

    private static GitHubWebhookReceiver receiver(MemoryStore store, int maxBodyBytes) {
        GitHubWebhookSecretProvider secrets = () -> new GitHubWebhookSecretProvider.SecretSet(
                new GitHubWebhookSecretProvider.Secret("active-v1", SECRET), Optional.empty());
        return new GitHubWebhookReceiver(JsonMapper.builder().build(),
                new GitHubWebhookVerifier(secrets), store, GitHubAppManifest.defaults(),
                new GitHubAppProperties(maxBodyBytes, Duration.ofDays(30), 300,
                        Duration.ofMinutes(1), Duration.ofSeconds(30), 5),
                GitHubWebhookRateLimiter.allowAll(), new SimpleMeterRegistry(), CLOCK);
    }

    private static GitHubWebhookReceiver.Request request(String event, byte[] body, String signature) {
        return new GitHubWebhookReceiver.Request("application/json", DELIVERY, event,
                signature, body, "127.0.0.1");
    }

    private static byte[] installationPayload() {
        return """
                {
                  "action":"created",
                  "installation":{
                    "id":991,
                    "account":{"login":"octo-org","id":7,"node_id":"O_org"},
                    "repository_selection":"selected",
                    "permissions":{"metadata":"read","pull_requests":"read","checks":"write"}
                  },
                  "sender":{"id":42}
                }
                """.getBytes(StandardCharsets.UTF_8);
    }

    private static String signature(byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
            return "sha256=" + java.util.HexFormat.of().formatHex(mac.doFinal(body));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static final class MemoryStore implements GitHubWebhookStore {
        private final Map<String, Delivery> deliveries = new LinkedHashMap<>();

        @Override
        public SaveResult save(Delivery delivery) {
            if (deliveries.containsKey(delivery.deliveryId())) return SaveResult.DUPLICATE;
            deliveries.put(delivery.deliveryId(), delivery);
            return SaveResult.SAVED;
        }
    }
}
