package io.springagentops.security;

import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/** One-use first-owner bootstrap gated by an explicit OIDC subject/email allowlist. */
public final class OidcBootstrapPolicy {

    private final Set<String> allowedSubjects;
    private final Set<String> allowedEmails;
    private final AuditPort audit;
    private final Clock clock;
    private final AtomicBoolean consumed = new AtomicBoolean();

    public OidcBootstrapPolicy(
            List<String> allowedSubjects,
            List<String> allowedEmails,
            AuditPort audit,
            Clock clock) {
        this.allowedSubjects = normalize(allowedSubjects, false);
        this.allowedEmails = normalize(allowedEmails, true);
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public boolean consume(String subject, String email) {
        if (consumed.get()) {
            return false;
        }
        String normalizedEmail =
                email == null ? null : email.strip().toLowerCase(Locale.ROOT);
        boolean allowlisted = subject != null && allowedSubjects.contains(subject.strip())
                || normalizedEmail != null && allowedEmails.contains(normalizedEmail);
        if (!allowlisted || !consumed.compareAndSet(false, true)) {
            return false;
        }
        String actorId = subject == null || subject.isBlank() ? normalizedEmail : subject.strip();
        audit.append(new AuditEvent(
                UUID.randomUUID(),
                actorId,
                clock.instant(),
                null,
                "BOOTSTRAP_CONSUMED",
                "default-organization",
                AuditSummary.digest(Map.of("actorId", actorId, "mode", "oidc"))));
        return true;
    }

    private static Set<String> normalize(List<String> values, boolean lowercase) {
        if (values == null) {
            return Set.of();
        }
        return values.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .map(value -> lowercase ? value.toLowerCase(Locale.ROOT) : value)
                .collect(Collectors.toUnmodifiableSet());
    }
}
