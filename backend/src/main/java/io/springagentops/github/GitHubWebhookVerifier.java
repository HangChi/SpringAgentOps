package io.springagentops.github;

import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class GitHubWebhookVerifier {
    private static final String PREFIX = "sha256=";
    private final GitHubWebhookSecretProvider secrets;

    public GitHubWebhookVerifier(GitHubWebhookSecretProvider secrets) {
        this.secrets = secrets;
    }

    public Optional<String> verify(byte[] rawBody, String signature, Instant now) {
        byte[] supplied = decode(signature);
        if (supplied == null || rawBody == null || now == null) return Optional.empty();
        GitHubWebhookSecretProvider.SecretSet current = secrets.current();
        boolean activeMatches = matches(current.active(), rawBody, supplied);
        GitHubWebhookSecretProvider.PreviousSecret previous = current.previous()
                .filter(value -> now.isBefore(value.acceptUntil())).orElse(null);
        boolean previousMatches = previous != null && matches(previous.secret(), rawBody, supplied);
        if (activeMatches) return Optional.of(current.active().keyVersion());
        return previousMatches ? Optional.of(previous.secret().keyVersion()) : Optional.empty();
    }

    private static boolean matches(GitHubWebhookSecretProvider.Secret secret,
                                   byte[] rawBody, byte[] supplied) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(secret.value(), "HmacSHA256"));
            return MessageDigest.isEqual(hmac.doFinal(rawBody), supplied);
        } catch (Exception exception) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", exception);
        }
    }

    private static byte[] decode(String signature) {
        if (signature == null || !signature.startsWith(PREFIX)
                || signature.length() != PREFIX.length() + 64) {
            return null;
        }
        try {
            return HexFormat.of().parseHex(signature.substring(PREFIX.length()));
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }
}
