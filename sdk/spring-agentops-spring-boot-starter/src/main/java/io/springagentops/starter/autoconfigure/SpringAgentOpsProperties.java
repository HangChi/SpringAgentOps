package io.springagentops.starter.autoconfigure;

import java.util.List;

import io.springagentops.sdk.internal.RedactionRules;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops")
class SpringAgentOpsProperties {

    /**
     * Whether SpringAgentOps telemetry collection and export are enabled.
     */
    private boolean enabled;

    private final Capture capture = new Capture();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Capture getCapture() {
        return capture;
    }

    static final class Capture {

        /**
         * Whether model and tool content is read and captured after client redaction.
         */
        private boolean content;

        private final Redaction redaction = new Redaction();

        public boolean isContent() {
            return content;
        }

        public void setContent(boolean content) {
            this.content = content;
        }

        public Redaction getRedaction() {
            return redaction;
        }
    }

    static final class Redaction {

        /**
         * Case-insensitive JSON field names whose values are replaced.
         */
        private List<String> fixedFieldNames =
                List.of("password", "token", "authorization", "cookie");

        /**
         * Bounded JSON Path expressions compiled when the application starts.
         */
        private List<String> jsonPath = List.of();

        /**
         * Case-insensitive HTTP header names whose values are replaced.
         */
        private List<String> headerNames = List.of("authorization", "cookie");

        /**
         * Case-insensitive URI query parameter names whose values are replaced.
         */
        private List<String> queryParameterNames = List.of();

        /**
         * Bounded regular expressions compiled when the application starts.
         */
        private List<String> regex = List.of();

        public List<String> getFixedFieldNames() {
            return fixedFieldNames;
        }

        public void setFixedFieldNames(List<String> fixedFieldNames) {
            this.fixedFieldNames = List.copyOf(fixedFieldNames);
        }

        public List<String> getJsonPath() {
            return jsonPath;
        }

        public void setJsonPath(List<String> jsonPath) {
            this.jsonPath = List.copyOf(jsonPath);
        }

        public List<String> getHeaderNames() {
            return headerNames;
        }

        public void setHeaderNames(List<String> headerNames) {
            this.headerNames = List.copyOf(headerNames);
        }

        public List<String> getQueryParameterNames() {
            return queryParameterNames;
        }

        public void setQueryParameterNames(List<String> queryParameterNames) {
            this.queryParameterNames = List.copyOf(queryParameterNames);
        }

        public List<String> getRegex() {
            return regex;
        }

        public void setRegex(List<String> regex) {
            this.regex = List.copyOf(regex);
        }

        RedactionRules toRules() {
            return new RedactionRules(
                    fixedFieldNames,
                    jsonPath,
                    headerNames,
                    queryParameterNames,
                    regex);
        }
    }
}
