package io.springagentops.security;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import io.springagentops.ingestion.RedactionPolicyPort;
import org.springframework.transaction.annotation.Transactional;

/** Versioned, fail-closed capture policy applied before the ingestion write boundary. */
@Transactional
public class CapturePolicyService implements RedactionPolicyPort {

    private static final String MASK = "[REDACTED]";
    private static final java.util.regex.Pattern NESTED_QUANTIFIER =
            java.util.regex.Pattern.compile("\\([^)]*[+*][^)]*\\)[+*{]");

    private final CapturePolicyRepository policies;
    private final AuditPort audit;
    private final Clock clock;
    private final ProjectSlugDirectory slugs;

    public CapturePolicyService(
            CapturePolicyRepository policies, AuditPort audit, Clock clock) {
        this(policies,audit,clock,new ProjectSlugDirectory(){public java.util.Optional<UUID>resolve(String slug){try{return java.util.Optional.of(UUID.fromString(slug));}catch(RuntimeException e){return java.util.Optional.empty();}}public java.util.Optional<String>slug(UUID id){return java.util.Optional.of(id.toString());}public void link(String slug,UUID id){}});
    }

    public CapturePolicyService(CapturePolicyRepository policies, AuditPort audit, Clock clock,
                                ProjectSlugDirectory slugs) {
        this.policies = Objects.requireNonNull(policies, "policies");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.slugs = Objects.requireNonNull(slugs, "slugs");
    }

    public CapturePolicyVersion publish(
            ProjectPrincipal actor,
            boolean captureEnabled,
            List<String> fixedKeys,
            List<String> regexes) {
        if (actor == null || (actor.role() != ProjectRole.OWNER
                && actor.role() != ProjectRole.MAINTAINER)) {
            throw new ProjectAccessDeniedException();
        }
        List<String> normalizedKeys = fixedKeys.stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
        List<String> safeRegexes = List.copyOf(regexes);
        compile(safeRegexes);
        long version = policies.nextVersion(actor.projectId());
        CapturePolicyVersion policy = new CapturePolicyVersion(
                UUID.randomUUID(), actor.projectId(), version, captureEnabled,
                normalizedKeys, safeRegexes, clock.instant(), actor.userId());
        policies.insert(policy);
        audit.append(new AuditEvent(
                UUID.randomUUID(), actor.userId(), clock.instant(), actor.projectId(),
                "CAPTURE_POLICY_PUBLISHED", policy.id().toString(),
                AuditSummary.digest(Map.of(
                        "version", version,
                        "captureEnabled", captureEnabled,
                        "fixedKeyCount", normalizedKeys.size(),
                        "regexCount", safeRegexes.size()))));
        return policy;
    }

    @Override
    public Result redact(String projectId, JsonNode normalizedTrace) {
        UUID scope;
        try {
            scope = slugs.resolve(projectId).orElseGet(() -> UUID.fromString(projectId));
        }
        catch (RuntimeException invalidProject) {
            return new Rejected("CAPTURE_POLICY_UNAVAILABLE");
        }
        CapturePolicyVersion policy = policies.current(scope).orElse(null);
        if (policy == null) {
            return new Rejected("CAPTURE_DISABLED");
        }
        JsonNode copy = normalizedTrace.deepCopy();
        if (!policy.captureEnabled() && containsCapturedContent(copy)) {
            return new Rejected("CAPTURE_DISABLED");
        }
        Set<String> fixedKeys = policy.fixedKeys().stream().collect(Collectors.toUnmodifiableSet());
        redactNode(copy, fixedKeys, compile(policy.regexes()));
        return new Redacted(copy);
    }

    public List<CapturePolicyVersion> history(ProjectPrincipal actor,int limit){if(actor==null)throw new ProjectAccessDeniedException();return policies.list(actor.projectId(),limit);}

    private static List<Pattern> compile(List<String> regexes) {
        List<Pattern> compiled = new ArrayList<>(regexes.size());
        for (String expression : regexes) {
            if (expression == null || expression.isBlank() || expression.length() > 512
                    || NESTED_QUANTIFIER.matcher(expression).find()) {
                throw new IllegalArgumentException("unsafe redaction regex");
            }
            try {
                compiled.add(Pattern.compile(expression));
            }
            catch (PatternSyntaxException exception) {
                throw new IllegalArgumentException("invalid redaction regex", exception);
            }
        }
        return List.copyOf(compiled);
    }

    private static void redactNode(
            JsonNode node, Set<String> fixedKeys, List<Pattern> patterns) {
        if (node instanceof ObjectNode object) {
            List<Map.Entry<String, JsonNode>> snapshot = new ArrayList<>();
            object.properties().forEach(snapshot::add);
            for (Map.Entry<String, JsonNode> field : snapshot) {
                if (fixedKeys.contains(field.getKey().toLowerCase(Locale.ROOT))) {
                    object.set(field.getKey(), TextNode.valueOf(MASK));
                }
                else {
                    JsonNode value = field.getValue();
                    if (value.isTextual()) {
                        object.set(field.getKey(), TextNode.valueOf(redactText(value.textValue(), patterns)));
                    }
                    else {
                        redactNode(value, fixedKeys, patterns);
                    }
                }
            }
        }
        else if (node instanceof ArrayNode array) {
            for (int index = 0; index < array.size(); index++) {
                JsonNode value = array.get(index);
                if (value.isTextual()) {
                    array.set(index, TextNode.valueOf(redactText(value.textValue(), patterns)));
                }
                else {
                    redactNode(value, fixedKeys, patterns);
                }
            }
        }
    }

    private static boolean containsCapturedContent(JsonNode node) {
        if (node.isObject() && "CAPTURED".equals(node.path("state").asText())) {
            return true;
        }
        for (JsonNode child : node) {
            if (containsCapturedContent(child)) {
                return true;
            }
        }
        return false;
    }

    private static String redactText(String value, List<Pattern> patterns) {
        String redacted = value;
        for (Pattern pattern : patterns) {
            redacted = pattern.matcher(redacted).replaceAll(MASK);
        }
        return redacted;
    }
}
