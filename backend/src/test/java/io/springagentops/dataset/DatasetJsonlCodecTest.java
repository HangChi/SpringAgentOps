package io.springagentops.dataset;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

final class DatasetJsonlCodecTest {

    private final DatasetJsonlCodec codec = new DatasetJsonlCodec(
            new ObjectMapper(), DatasetProperties.defaults());

    @Test
    void reportsPhysicalLineAndJsonPointerWithoutReturningUnboundedDetails() {
        String jsonl = """
                {"id":"case-1","name":"valid","input":{"question":"safe"}}

                {"id":"case-2","name":"wrong tags","input":{},"tags":"not-an-array"}
                {"id":"case-2","name":"duplicate","input":{}}
                {"name":4,"input":{}}
                """;

        DatasetJsonlCodec.ParseResult result = codec.parse(jsonl.getBytes(StandardCharsets.UTF_8));

        assertThat(result.valid()).isFalse();
        assertThat(result.totalErrors()).isEqualTo(3);
        assertThat(result.errors()).extracting(
                        DatasetJsonlCodec.LineError::line,
                        DatasetJsonlCodec.LineError::path,
                        DatasetJsonlCodec.LineError::code)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(3L, "/tags", "TYPE"),
                        org.assertj.core.groups.Tuple.tuple(4L, "/id", "DUPLICATE_ID"),
                        org.assertj.core.groups.Tuple.tuple(5L, "/name", "TYPE"));
    }

    @Test
    void appliesDefaultsNormalizesTagsAndRoundTripsStableUtf8Jsonl() throws Exception {
        String jsonl = """
                {"id":"b","name":"second","input":null,"metadata":{"priority":2},"tags":[" Smoke ","smoke","API"],"enabled":false}
                {"id":"a","name":"first","input":{"x":1},"expectedOutput":[1,2]}
                """;

        DatasetJsonlCodec.ParseResult parsed = codec.parse(jsonl.getBytes(StandardCharsets.UTF_8));
        byte[] exported = codec.export(parsed.cases());
        DatasetJsonlCodec.ParseResult reparsed = codec.parse(exported);

        assertThat(parsed.valid()).isTrue();
        assertThat(parsed.cases().getFirst().tags()).containsExactly("Smoke", "API");
        assertThat(new String(exported, StandardCharsets.UTF_8).lines().toList())
                .extracting(line -> new ObjectMapper().readTree(line).path("id").asText())
                .containsExactly("a", "b");
        assertThat(reparsed.cases()).containsExactlyElementsOf(
                parsed.cases().stream().sorted(java.util.Comparator.comparing(
                        DatasetJsonlCodec.TestCase::id)).toList());
    }

    @Test
    void rejectsUnknownFieldsAndHardLimitsBeforeCommitCanStart() {
        DatasetProperties limits = new DatasetProperties();
        limits.setMaxCases(1);
        limits.setMaxLineBytes(80);
        limits.setMaxFileBytes(200);
        limits.setMaxJsonDepth(3);
        DatasetJsonlCodec bounded = new DatasetJsonlCodec(new ObjectMapper(), limits);
        String jsonl = """
                {"name":"one","input":{},"secret":"must-not-pass"}
                {"name":"two","input":{"a":{"b":{"c":1}}}}
                """;

        DatasetJsonlCodec.ParseResult result = bounded.parse(jsonl.getBytes(StandardCharsets.UTF_8));

        assertThat(result.valid()).isFalse();
        assertThat(result.errors()).extracting(DatasetJsonlCodec.LineError::code)
                .contains("UNKNOWN_FIELD", "LIMIT");
    }

    @Test
    void validationDetailsAreBoundedWhileTotalErrorsContinueCounting() {
        DatasetProperties limits = DatasetProperties.defaults();
        limits.setMaxValidationErrors(2);
        DatasetJsonlCodec bounded = new DatasetJsonlCodec(new ObjectMapper(), limits);
        String jsonl = "{\"name\":1,\"input\":{}}\n".repeat(20);

        DatasetJsonlCodec.ParseResult result = bounded.parse(jsonl.getBytes(StandardCharsets.UTF_8));

        assertThat(result.errors()).hasSize(2);
        assertThat(result.totalErrors()).isEqualTo(20);
    }

    @Test
    void tenThousandCaseImportAndExportStayWithinTheDeclaredLoadEnvelope() {
        String jsonl = java.util.stream.IntStream.range(0, 10_000)
                .mapToObj(index -> "{\"id\":\"case-" + index
                        + "\",\"name\":\"load\",\"input\":" + index + "}")
                .collect(java.util.stream.Collectors.joining("\n", "", "\n"));

        assertTimeout(Duration.ofSeconds(5), () -> {
            DatasetJsonlCodec.ParseResult parsed = codec.parse(jsonl.getBytes(StandardCharsets.UTF_8));
            assertThat(parsed.valid()).isTrue();
            assertThat(parsed.cases()).hasSize(10_000);
            assertThat(codec.export(parsed.cases())).isNotEmpty();
        });
    }

    @Test
    void exportOrdersIdentifiersByUnsignedUtf8Bytes() throws Exception {
        String supplementary = "\uD800\uDC00";
        String privateUse = "\uE000";
        String jsonl = "{\"id\":\"" + supplementary + "\",\"name\":\"s\",\"input\":{}}\n"
                + "{\"id\":\"" + privateUse + "\",\"name\":\"p\",\"input\":{}}\n";

        DatasetJsonlCodec.ParseResult parsed = codec.parse(jsonl.getBytes(StandardCharsets.UTF_8));
        String firstId = new ObjectMapper().readTree(
                new String(codec.export(parsed.cases()), StandardCharsets.UTF_8).lines().findFirst().orElseThrow())
                .path("id").asText();

        assertThat(firstId).isEqualTo(privateUse);
    }
}
