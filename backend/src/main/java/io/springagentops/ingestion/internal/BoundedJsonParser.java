package io.springagentops.ingestion.internal;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.ingestion.IngestionProperties;

/** Applies depth and token limits before building the JSON tree. */
public final class BoundedJsonParser {

    private final JsonFactory factory;
    private final int maxTokens;

    public BoundedJsonParser(IngestionProperties limits) {
        this.factory = JsonFactory.builder()
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(limits.maxJsonDepth())
                        .maxStringLength(Math.max(65_536, limits.maxDecompressedBytes()))
                        .build())
                .build();
        this.maxTokens = limits.maxJsonTokens();
    }

    public JsonNode parse(byte[] body, ObjectMapper treeMapper) throws IOException {
        int tokens = 0;
        try (JsonParser counter = factory.createParser(body)) {
            while (counter.nextToken() != null) {
                if (++tokens > maxTokens) {
                    throw new JsonLimitException();
                }
            }
        }
        try (JsonParser parser = factory.createParser(body)) {
            JsonNode value = treeMapper.readTree(parser);
            if (value == null || parser.nextToken() != null) {
                throw new IOException("JSON must contain exactly one value");
            }
            return value;
        }
    }

    public static final class JsonLimitException extends IOException {
        private JsonLimitException() {
            super("JSON_LIMIT_EXCEEDED");
        }
    }
}
