package io.springagentops.github;

import java.util.List;
import java.util.regex.Pattern;

public final class PrCheckSummaryFormatter {
    static final int MAX_SUMMARY = 65_535;
    private static final Pattern TOKEN =
            Pattern.compile("(?i)gh[psuor]_[A-Za-z0-9_]{12,}");

    public CheckRunClient.Output completed(EvaluationCommandPort.Result result) {
        String gate = switch (result.state()) {
            case PASSED -> "PASSED";
            case FAILED -> "FAILED";
            case NOT_EVALUATED -> "NOT_EVALUATED";
            case EXECUTION_ERROR -> "EXECUTION_ERROR";
            case TIMED_OUT -> "TIMED_OUT";
            case RUNNING -> "RUNNING";
        };
        StringBuilder summary = new StringBuilder("Gate: ").append(gate).append('\n');
        appendBounded(summary, sanitize(result.metrics()), 4_000);
        List<String> failures = result.failures().stream().limit(10).toList();
        if (!failures.isEmpty()) {
            summary.append("\nTop failing cases:\n");
            failures.forEach(item -> {
                summary.append("- ");
                appendBounded(summary, sanitize(item), 512);
                summary.append('\n');
            });
        }
        return new CheckRunClient.Output("SpringAgentOps evaluation " + gate,
                truncate(summary.toString()), result.detailsUrl());
    }

    public CheckRunClient.Output message(String title, String message, String detailsUrl) {
        return new CheckRunClient.Output(sanitize(title), truncate(sanitize(message)), detailsUrl);
    }

    private static void appendBounded(StringBuilder target, String value, int max) {
        if (value == null) return;
        target.append(value, 0, Math.min(value.length(), max));
        if (value.length() > max) target.append("…");
    }

    private static String truncate(String value) {
        return value.length() <= MAX_SUMMARY ? value : value.substring(0, MAX_SUMMARY - 1) + "…";
    }

    private static String sanitize(String value) {
        if (value == null) return "";
        return TOKEN.matcher(value).replaceAll("[REDACTED]")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "");
    }
}
