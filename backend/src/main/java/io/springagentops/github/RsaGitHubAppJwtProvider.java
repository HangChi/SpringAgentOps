package io.springagentops.github;

import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

public final class RsaGitHubAppJwtProvider implements GitHubAppJwtProvider {
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();

    private final GitHubPrivateKeyProvider keys;
    private final Clock clock;
    private final ObjectMapper json;

    public RsaGitHubAppJwtProvider(
            GitHubPrivateKeyProvider keys, Clock clock, ObjectMapper json) {
        this.keys = keys;
        this.clock = clock;
        this.json = json;
    }

    @Override
    public String createJwt() {
        try {
            GitHubPrivateKeyProvider.KeyMaterial key = keys.current();
            long now = clock.instant().getEpochSecond();
            String header = encode(json.writeValueAsBytes(Map.of(
                    "alg", "RS256", "typ", "JWT", "kid", key.keyVersion())));
            String claims = encode(json.writeValueAsBytes(Map.of(
                    "iat", now - 60, "exp", now + 540, "iss", key.appId())));
            String signingInput = header + "." + claims;
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key.privateKey());
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signingInput + "." + encode(signature.sign());
        } catch (Exception exception) {
            throw new GitHubAppException(503, "GITHUB_APP_JWT_UNAVAILABLE",
                    "unable to create GitHub App authentication");
        }
    }

    private static String encode(byte[] value) {
        return BASE64.encodeToString(value);
    }

    @Override
    public String toString() {
        return "RsaGitHubAppJwtProvider[keys=[REDACTED]]";
    }
}
