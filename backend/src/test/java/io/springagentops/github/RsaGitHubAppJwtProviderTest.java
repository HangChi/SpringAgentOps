package io.springagentops.github;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class RsaGitHubAppJwtProviderTest {

    @Test
    void signsShortLivedRs256AppJwtWithoutExposingPrivateMaterial() throws Exception {
        var pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        RsaGitHubAppJwtProvider provider = new RsaGitHubAppJwtProvider(
                () -> new GitHubPrivateKeyProvider.KeyMaterial(12345, "key-v2", pair.getPrivate()),
                Clock.fixed(Instant.parse("2026-07-26T03:00:00Z"), ZoneOffset.UTC),
                JsonMapper.builder().build());

        String jwt = provider.createJwt();
        String[] parts = jwt.split("\\.");
        assertThat(parts).hasSize(3);
        assertThat(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8))
                .contains("\"alg\":\"RS256\"");
        assertThat(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
                .contains("\"iss\":12345", "\"iat\":");
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(pair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verifier.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
        assertThat(provider.toString()).doesNotContain(pair.getPrivate().toString());
    }
}
