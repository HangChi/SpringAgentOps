package io.springagentops.security;

import java.nio.CharBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import org.springframework.transaction.annotation.Transactional;

/** CSPRNG generation, show-once response, slow hashing, authentication and rotation. */
@Transactional
public class ApiKeyService {

    private static final String MARKER = "saops_";
    private static final int PBKDF2_ITERATIONS = 120_000;
    private static final int DERIVED_BITS = 256;

    private final ApiKeyRepository keys;
    private final ApiKeyPepperProvider peppers;
    private final SecureRandom random;
    private final Clock clock;
    private final AuditPort audit;

    public ApiKeyService(
            ApiKeyRepository keys,
            ApiKeyPepperProvider peppers,
            SecureRandom random,
            Clock clock,
            AuditPort audit) {
        this.keys = Objects.requireNonNull(keys, "keys");
        this.peppers = Objects.requireNonNull(peppers, "peppers");
        this.random = Objects.requireNonNull(random, "random");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.audit = Objects.requireNonNull(audit, "audit");
    }

    public CreatedApiKey create(ProjectPrincipal actor, String label, Instant expiresAt) {
        requireOwner(actor);
        CreatedApiKey created = createForProject(actor.projectId(), label, expiresAt);
        append(actor, "API_KEY_CREATED", created.id(), Map.of(
                "label", label,
                "prefix", created.prefix(),
                "expires", expiresAt == null ? "never" : expiresAt.toString()));
        return created;
    }

    public Optional<ProjectKeyAuthentication> authenticate(String rawValue) {
        ParsedKey parsed = parse(rawValue);
        if (parsed == null) {
            return Optional.empty();
        }
        Optional<StoredApiKey> found = keys.findByPrefix(parsed.prefix());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        StoredApiKey stored = found.orElseThrow();
        Instant now = clock.instant();
        if (!stored.activeAt(now)) {
            return Optional.empty();
        }
        char[] pepper = peppers.resolve(stored.pepperReference());
        if (pepper == null) {
            return Optional.empty();
        }
        byte[] expected;
        byte[] actual;
        try {
            expected = HexFormat.of().parseHex(stored.hash());
            actual = derive(rawValue, pepper, HexFormat.of().parseHex(stored.salt()));
        }
        catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
        finally {
            Arrays.fill(pepper, '\0');
        }
        boolean matches = MessageDigest.isEqual(expected, actual);
        Arrays.fill(actual, (byte) 0);
        if (!matches) {
            return Optional.empty();
        }
        StoredApiKey used = stored.usedAt(now);
        keys.replace(used, stored.version());
        return Optional.of(new ProjectKeyAuthentication(stored.projectId(), stored.id()));
    }

    public void revoke(ProjectPrincipal actor, UUID keyId) {
        requireOwner(actor);
        StoredApiKey stored = scoped(actor, keyId);
        keys.replace(stored.revoke(clock.instant()), stored.version());
        append(actor, "API_KEY_REVOKED", keyId, Map.of("prefix", stored.prefix()));
    }

    public CreatedApiKey rotate(ProjectPrincipal actor, UUID keyId, Duration overlap) {
        requireOwner(actor);
        if (overlap == null || overlap.isNegative() || overlap.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("overlap must be between zero and 24 hours");
        }
        StoredApiKey old = scoped(actor, keyId);
        CreatedApiKey replacement =
                createForProject(old.projectId(), old.label() + "-rotation", old.expiresAt());
        keys.replace(old.scheduleRevocation(clock.instant().plus(overlap)), old.version());
        append(actor, "API_KEY_ROTATED", keyId, Map.of(
                "replacementId", replacement.id(),
                "overlapSeconds", overlap.toSeconds()));
        return replacement;
    }

    public List<ApiKeyMetadata> list(ProjectPrincipal actor, int limit) {
        requireOwner(actor);
        return keys.list(actor.projectId(), limit).stream().map(value -> new ApiKeyMetadata(value.id(),
                value.label(), value.prefix(), value.createdAt(), value.expiresAt(), value.revokeAfter(),
                value.revokedAt(), value.lastUsedAt(), value.version())).toList();
    }

    public record ApiKeyMetadata(UUID id,String label,String prefix,Instant createdAt,Instant expiresAt,
                                 Instant revokeAfter,Instant revokedAt,Instant lastUsedAt,long version) { }

    private CreatedApiKey createForProject(UUID projectId, String label, Instant expiresAt) {
        if (label == null || label.isBlank() || label.length() > 128) {
            throw new IllegalArgumentException("label must contain 1 to 128 characters");
        }
        Instant now = clock.instant();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("expiresAt must be in the future");
        }
        String prefix = randomToken(9);
        String rawValue = MARKER + prefix + "_" + randomToken(32);
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        Pepper pepper = peppers.current();
        char[] pepperValue = pepper.value();
        byte[] hash;
        try {
            hash = derive(rawValue, pepperValue, salt);
        }
        finally {
            Arrays.fill(pepperValue, '\0');
        }
        StoredApiKey stored = new StoredApiKey(
                UUID.randomUUID(), projectId, label, prefix,
                HexFormat.of().formatHex(salt), HexFormat.of().formatHex(hash),
                pepper.reference(), now, expiresAt, null, null, null, 1);
        Arrays.fill(hash, (byte) 0);
        keys.insert(stored);
        return new CreatedApiKey(
                stored.id(), projectId, label, prefix, rawValue, expiresAt);
    }

    private StoredApiKey scoped(ProjectPrincipal actor, UUID keyId) {
        StoredApiKey stored = keys.find(keyId).orElseThrow(ProjectAccessDeniedException::new);
        if (!stored.projectId().equals(actor.projectId())) {
            throw new ProjectAccessDeniedException();
        }
        return stored;
    }

    private static void requireOwner(ProjectPrincipal actor) {
        if (actor == null || actor.role() != ProjectRole.OWNER) {
            throw new ProjectAccessDeniedException();
        }
    }

    private void append(
            ProjectPrincipal actor, String action, UUID keyId, Map<String, ?> values) {
        audit.append(new AuditEvent(
                UUID.randomUUID(),
                actor.userId(),
                clock.instant(),
                actor.projectId(),
                action,
                "api-key:" + keyId,
                AuditSummary.digest(values)));
    }

    private String randomToken(int byteCount) {
        byte[] value = new byte[byteCount];
        random.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static byte[] derive(String rawValue, char[] pepper, byte[] salt) {
        char[] raw = rawValue.toCharArray();
        char[] combined = new char[raw.length + 1 + pepper.length];
        CharBuffer.wrap(combined).put(raw).put(':').put(pepper);
        PBEKeySpec spec = new PBEKeySpec(combined, salt, PBKDF2_ITERATIONS, DERIVED_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        }
        catch (GeneralSecurityException exception) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 is required by the JVM", exception);
        }
        finally {
            spec.clearPassword();
            Arrays.fill(raw, '\0');
            Arrays.fill(combined, '\0');
        }
    }

    private static ParsedKey parse(String rawValue) {
        int separator = MARKER.length() + 12;
        if (rawValue == null
                || rawValue.length() != separator + 1 + 43
                || !rawValue.startsWith(MARKER)
                || rawValue.charAt(separator) != '_') {
            return null;
        }
        String prefix = rawValue.substring(MARKER.length(), separator);
        String secret = rawValue.substring(separator + 1);
        if (!prefix.matches("[A-Za-z0-9_-]{12}") || !secret.matches("[A-Za-z0-9_-]{43}")) {
            return null;
        }
        return new ParsedKey(prefix);
    }

    private record ParsedKey(String prefix) {
    }
}
