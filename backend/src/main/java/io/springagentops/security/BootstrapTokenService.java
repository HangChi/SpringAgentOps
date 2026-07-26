package io.springagentops.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Explicit, local-only, one-use bootstrap credential. */
public final class BootstrapTokenService {

    private final byte[] configuredToken;
    private final AuditPort audit;
    private final Clock clock;
    private final AtomicBoolean consumed = new AtomicBoolean();

    public BootstrapTokenService(String configuredToken, AuditPort audit, Clock clock) {
        this.configuredToken = configuredToken == null
                ? new byte[0]
                : configuredToken.getBytes(StandardCharsets.UTF_8);
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public boolean consume(String candidate, String actorId) {
        if (configuredToken.length == 0 || candidate == null || consumed.get()) {
            return false;
        }
        byte[] supplied = candidate.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(configuredToken, supplied)
                || !consumed.compareAndSet(false, true)) {
            return false;
        }
        audit.append(new AuditEvent(
                UUID.randomUUID(),
                actorId,
                clock.instant(),
                null,
                "BOOTSTRAP_CONSUMED",
                "default-organization",
                AuditSummary.digest(Map.of("actorId", actorId, "mode", "local"))));
        return true;
    }
}
