package io.springagentops.github;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public final class PrCheckTriggerPolicy {
    private static final Set<String> ACTIONS =
            Set.of("opened", "reopened", "synchronize", "ready_for_review");

    public Decision evaluate(PrCheckConfiguration configuration, Request request) {
        if (!configuration.enabled()) return skip("DISABLED");
        if (!ACTIONS.contains(request.action())) return skip("ACTION_NOT_SUPPORTED");
        if (request.draft()) return skip("DRAFT");
        if (!glob(configuration.baseBranch()).matcher(request.baseBranch()).matches()) {
            return skip("BASE_BRANCH_NOT_MATCHED");
        }
        if (!request.permissions().contains("pull_requests:read")
                || !request.permissions().contains("checks:write")) {
            return new Decision(Outcome.NOT_EVALUATED, "PERMISSION_NOT_EVALUATED");
        }
        if (!request.filesComplete()) {
            return new Decision(Outcome.NOT_EVALUATED, "TRIGGER_NOT_EVALUATED");
        }
        boolean matched = request.changedPaths().stream().anyMatch(path ->
                configuration.excludePaths().stream().noneMatch(rule -> matches(rule, path))
                        && (configuration.includePaths().isEmpty()
                        || configuration.includePaths().stream().anyMatch(rule -> matches(rule, path))));
        return matched ? new Decision(Outcome.TRIGGER, "MATCHED") : skip("PATH_NOT_MATCHED");
    }

    private static boolean matches(String rule, String path) {
        return path != null && pathGlob(rule).matcher(path.replace('\\', '/')).matches();
    }

    private static Pattern pathGlob(String rule) {
        if (rule == null || rule.isBlank()) return Pattern.compile("(?!)");
        String value = rule.replace('\\', '/');
        boolean rooted = value.startsWith("/");
        if (rooted) value = value.substring(1);
        boolean directory = value.endsWith("/");
        if (directory) value = value.substring(0, value.length() - 1);
        boolean containsSlash = value.contains("/");
        if (!rooted && !containsSlash) value = "**/" + value;
        if (directory) value += "/**";
        return glob(value);
    }

    private static Pattern glob(String rule) {
        if (rule == null || rule.isBlank()) return Pattern.compile("(?!)");
        String value = rule.replace('\\', '/');
        StringBuilder regex = new StringBuilder("^");
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (current == '*') {
                boolean doubleStar = index + 1 < value.length() && value.charAt(index + 1) == '*';
                if (doubleStar) {
                    index++;
                    if (index + 1 < value.length() && value.charAt(index + 1) == '/') {
                        index++;
                        regex.append("(?:.*/)?");
                    } else {
                        regex.append(".*");
                    }
                } else {
                    regex.append("[^/]*");
                }
            } else if (current == '?') {
                regex.append("[^/]");
            } else {
                if (".+()^$|{}[]".indexOf(current) >= 0) regex.append('\\');
                regex.append(current);
            }
        }
        return Pattern.compile(regex.append('$').toString());
    }

    private static Decision skip(String reason) {
        return new Decision(Outcome.SKIP, reason);
    }

    public enum Outcome { TRIGGER, SKIP, NOT_EVALUATED }

    public record Decision(Outcome outcome, String reason) { }

    public record Request(String action, boolean draft, String baseBranch,
                          List<String> changedPaths, boolean filesComplete, boolean fork,
                          Set<String> permissions) {
        public Request {
            changedPaths = changedPaths == null ? List.of() : List.copyOf(changedPaths);
            permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
        }
    }
}
