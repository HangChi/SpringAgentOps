package io.springagentops.trace.query;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops.trace.query")
public class TraceQueryProperties {

    private String cursorSecret;

    public String getCursorSecret() {
        return cursorSecret;
    }

    public void setCursorSecret(String cursorSecret) {
        this.cursorSecret = cursorSecret;
    }

    byte[] cursorSecretBytes() {
        if (cursorSecret == null || cursorSecret.isBlank()) {
            byte[] generated = new byte[32];
            new SecureRandom().nextBytes(generated);
            return generated;
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(cursorSecret);
        }
        catch (IllegalArgumentException exception) {
            decoded = cursorSecret.getBytes(StandardCharsets.UTF_8);
        }
        if (decoded.length < 32) {
            throw new IllegalArgumentException("cursorSecret must contain at least 32 bytes");
        }
        return decoded;
    }
}
