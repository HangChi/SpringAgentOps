package io.springagentops.sdk.contract;

import java.util.List;

import io.springagentops.sdk.ContentCandidate;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.internal.DefaultContentRedactor;
import io.springagentops.sdk.internal.RedactionRules;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class StructuredContentRedactionTest {

    @Test
    void jsonPathRedactsEveryArrayMatch() {
        String secret = "json-path-secret";
        DefaultContentRedactor redactor = redactor(
                List.of("$.users[*].credential"), List.of(), List.of());

        RedactionResult result = redactor.redact(new ContentCandidate(
                ContentCandidate.Source.TOOL_ARGUMENTS,
                ContentCandidate.Format.JSON,
                "application/json",
                "{\"users\":[{\"credential\":\"" + secret
                        + "\"},{\"credential\":\"second-secret\"}]}"));

        assertThat(result).isInstanceOfSatisfying(
                RedactionResult.Captured.class,
                captured -> assertThat(captured.value())
                        .contains("[REDACTED]")
                        .doesNotContain(secret, "second-secret"));
    }

    @Test
    void headerNamesAreMatchedCaseInsensitively() {
        String secret = "header-secret";
        DefaultContentRedactor redactor = redactor(
                List.of(), List.of("authorization", "cookie"), List.of());

        RedactionResult result = redactor.redact(new ContentCandidate(
                ContentCandidate.Source.TOOL_ARGUMENTS,
                ContentCandidate.Format.HTTP_HEADERS,
                "text/http-headers",
                "AUTHORIZATION: Bearer " + secret
                        + "\r\nCookie: session=second-secret\r\nX-Safe: visible"));

        assertThat(result).isInstanceOfSatisfying(
                RedactionResult.Captured.class,
                captured -> assertThat(captured.value())
                        .contains("AUTHORIZATION: [REDACTED]")
                        .contains("Cookie: [REDACTED]")
                        .contains("X-Safe: visible")
                        .doesNotContain(secret, "second-secret"));
    }

    @Test
    void queryParameterNamesAreMatchedCaseInsensitively() {
        String secret = "query-secret";
        DefaultContentRedactor redactor = redactor(
                List.of(), List.of(), List.of("access_token"));

        RedactionResult result = redactor.redact(new ContentCandidate(
                ContentCandidate.Source.TOOL_ARGUMENTS,
                ContentCandidate.Format.URI,
                "text/uri-list",
                "https://example.test/items?safe=visible&ACCESS_TOKEN=" + secret
                        + "#result"));

        assertThat(result).isInstanceOfSatisfying(
                RedactionResult.Captured.class,
                captured -> assertThat(captured.value())
                        .startsWith("https://example.test/items?safe=visible&ACCESS_TOKEN=")
                        .contains("[REDACTED]")
                        .endsWith("#result")
                        .doesNotContain(secret));
    }

    @Test
    void malformedJsonFailsClosedWithoutRetainingTheCanary() {
        assertFailsClosed(
                ContentCandidate.Format.JSON,
                "application/json",
                "{\"password\":\"malformed-json-secret");
    }

    @Test
    void malformedHeadersFailClosedWithoutRetainingTheCanary() {
        assertFailsClosed(
                ContentCandidate.Format.HTTP_HEADERS,
                "text/http-headers",
                "missing-colon malformed-header-secret");
    }

    @Test
    void malformedUriFailsClosedWithoutRetainingTheCanary() {
        assertFailsClosed(
                ContentCandidate.Format.URI,
                "text/uri-list",
                "https://example.test/?access_token=%ZZmalformed-uri-secret");
    }

    private static void assertFailsClosed(
            ContentCandidate.Format format,
            String mediaType,
            String value) {
        RedactionResult result = redactor(
                List.of(), List.of("authorization"), List.of("access_token"))
                .redact(new ContentCandidate(
                        ContentCandidate.Source.TOOL_ARGUMENTS,
                        format,
                        mediaType,
                        value));

        assertThat(result).isEqualTo(new RedactionResult.NotCaptured(
                RedactionResult.Reason.REDACTION_FAILED));
        assertThat(result.toString()).doesNotContain(value);
    }

    private static DefaultContentRedactor redactor(
            List<String> jsonPaths,
            List<String> headerNames,
            List<String> queryNames) {
        return new DefaultContentRedactor(new RedactionRules(
                List.of(), jsonPaths, headerNames, queryNames, List.of()));
    }
}
