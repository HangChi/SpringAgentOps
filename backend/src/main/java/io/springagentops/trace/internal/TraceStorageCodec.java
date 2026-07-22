package io.springagentops.trace.internal;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

final class TraceStorageCodec {

    private static final SecureRandom RANDOM = new SecureRandom();

    private TraceStorageCodec() {
    }

    static byte[] uuid() {
        byte[] value = new byte[16];
        RANDOM.nextBytes(value);
        long milliseconds = System.currentTimeMillis();
        for (int index = 5; index >= 0; index--) {
            value[index] = (byte) milliseconds;
            milliseconds >>>= 8;
        }
        value[6] = (byte) ((value[6] & 0x0f) | 0x70);
        value[8] = (byte) ((value[8] & 0x3f) | 0x80);
        return value;
    }

    static String uuidString(byte[] bytes) {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong()).toString();
    }

    static byte[] hex(String value, int byteLength, String field) {
        if (value == null || value.length() != byteLength * 2) {
            throw new IllegalArgumentException(field + " must contain " + (byteLength * 2) + " hex characters");
        }
        try {
            return HexFormat.of().parseHex(value);
        }
        catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(field + " must be lowercase or uppercase hexadecimal", exception);
        }
    }

    static String hex(byte[] value) {
        return HexFormat.of().formatHex(value);
    }

    static byte[] canonicalDigest(ObjectMapper json, JsonNode node) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(
                    json.writeValueAsBytes(sort(node, json)));
        }
        catch (NoSuchAlgorithmException | JsonProcessingException exception) {
            throw new IllegalStateException("SHA-256 canonical digest unavailable", exception);
        }
    }

    static String json(ObjectMapper mapper, JsonNode node) {
        try {
            return mapper.writeValueAsString(node);
        }
        catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("cannot serialize normalized trace", exception);
        }
    }

    static LocalDateTime timestamp(JsonNode node, String field, boolean required) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull() || value.asText().isBlank()) {
            if (required) {
                throw new IllegalArgumentException(field + " is required");
            }
            return null;
        }
        return LocalDateTime.ofInstant(Instant.parse(value.asText()), ZoneOffset.UTC);
    }

    private static JsonNode sort(JsonNode value, ObjectMapper json) {
        if (value.isObject()) {
            ObjectNode sorted = json.createObjectNode();
            Map<String, JsonNode> fields = new TreeMap<>(Comparator.naturalOrder());
            value.properties().forEach(entry -> fields.put(entry.getKey(), entry.getValue()));
            fields.forEach((key, child) -> sorted.set(key, sort(child, json)));
            return sorted;
        }
        if (value.isArray()) {
            ArrayNode array = json.createArrayNode();
            value.forEach(child -> array.add(sort(child, json)));
            return array;
        }
        return value;
    }
}
