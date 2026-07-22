package io.springagentops.trace.query.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import io.springagentops.trace.query.TraceQueryRepository;

public final class CursorCodec {

    private static final int MAX_TOKEN_LENGTH = 4_096;
    private static final byte VERSION = 1;

    private final byte[] secret;

    public CursorCodec(byte[] secret) {
        if (secret == null || secret.length < 32) {
            throw new IllegalArgumentException("cursor secret must contain at least 32 bytes");
        }
        this.secret = secret.clone();
    }

    public String encode(
            String projectId,
            TraceQueryRepository.Filter filter,
            TraceQueryRepository.CursorPosition position) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeByte(VERSION);
                output.writeUTF(projectId);
                output.writeUTF(fingerprint(filter));
                output.writeLong(position.startedAt().getEpochSecond());
                output.writeInt(position.startedAt().getNano());
                output.writeUTF(position.traceId());
            }
            byte[] payload = bytes.toByteArray();
            Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
            return encoder.encodeToString(payload) + "." + encoder.encodeToString(sign(payload));
        }
        catch (IOException exception) {
            throw new IllegalStateException("cannot encode cursor", exception);
        }
    }

    public TraceQueryRepository.CursorPosition decode(
            String token,
            String projectId,
            TraceQueryRepository.Filter filter) {
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
            throw new InvalidCursorException();
        }
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 2) {
                throw new InvalidCursorException();
            }
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] payload = decoder.decode(parts[0]);
            byte[] signature = decoder.decode(parts[1]);
            if (!MessageDigest.isEqual(signature, sign(payload))) {
                throw new InvalidCursorException();
            }
            try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
                if (input.readByte() != VERSION
                        || !input.readUTF().equals(projectId)
                        || !input.readUTF().equals(fingerprint(filter))) {
                    throw new InvalidCursorException();
                }
                Instant startedAt = Instant.ofEpochSecond(input.readLong(), input.readInt());
                String traceId = input.readUTF();
                if (input.available() != 0 || !traceId.matches("[0-9a-f]{32}")) {
                    throw new InvalidCursorException();
                }
                return new TraceQueryRepository.CursorPosition(startedAt, traceId);
            }
        }
        catch (IllegalArgumentException | IOException exception) {
            if (exception instanceof InvalidCursorException invalid) {
                throw invalid;
            }
            throw new InvalidCursorException();
        }
    }

    private String fingerprint(TraceQueryRepository.Filter filter) {
        String canonical = value(filter.from()) + '\n'
                + value(filter.to()) + '\n'
                + value(filter.status()) + '\n'
                + value(filter.environment()) + '\n'
                + value(filter.serviceName()) + '\n'
                + value(filter.agent()) + '\n'
                + value(filter.model()) + '\n'
                + value(filter.tool()) + '\n'
                + value(filter.minDurationMs()) + '\n'
                + value(filter.traceId());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        }
        catch (GeneralSecurityException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private byte[] sign(byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(payload);
        }
        catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", exception);
        }
    }

    private static String value(Object value) {
        return value == null ? "-" : value.toString();
    }

    public static final class InvalidCursorException extends IllegalArgumentException {
        public InvalidCursorException() {
            super("cursor is invalid for this query");
        }
    }
}
