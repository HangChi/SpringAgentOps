package io.springagentops.github;

import java.security.PrivateKey;

@FunctionalInterface
public interface GitHubPrivateKeyProvider {
    KeyMaterial current();

    record KeyMaterial(long appId, String keyVersion, PrivateKey privateKey) {
        public KeyMaterial {
            if (appId < 1 || keyVersion == null || keyVersion.isBlank() || privateKey == null) {
                throw new IllegalArgumentException("app id, key version and private key are required");
            }
        }

        @Override
        public String toString() {
            return "KeyMaterial[appId=" + appId + ", keyVersion=" + keyVersion
                    + ", privateKey=[REDACTED]]";
        }
    }
}
