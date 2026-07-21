package io.springagentops.sdk.internal;

import java.util.List;

public record RedactionRules(
        List<String> fixedFieldNames,
        List<String> jsonPaths,
        List<String> headerNames,
        List<String> queryParameterNames,
        List<String> regex) {

    private static final int MAX_RULES = 128;
    private static final int MAX_RULE_LENGTH = 1_024;

    public RedactionRules {
        fixedFieldNames = validated(
                fixedFieldNames, "springagentops.capture.redaction.fixed-field-names");
        jsonPaths = validated(
                jsonPaths, "springagentops.capture.redaction.json-path");
        headerNames = validated(
                headerNames, "springagentops.capture.redaction.header-names");
        queryParameterNames = validated(
                queryParameterNames,
                "springagentops.capture.redaction.query-parameter-names");
        regex = validated(regex, "springagentops.capture.redaction.regex");
    }

    private static List<String> validated(List<String> rules, String propertyName) {
        if (rules == null || rules.size() > MAX_RULES) {
            throw new RedactionConfigurationException(propertyName);
        }
        for (String rule : rules) {
            if (rule == null || rule.isBlank() || rule.length() > MAX_RULE_LENGTH) {
                throw new RedactionConfigurationException(propertyName);
            }
        }
        return List.copyOf(rules);
    }
}
