package io.springagentops.sdk;

import java.util.Objects;

public final class ExportRequest {

    private final String idempotencyKey;
    private final byte[] uncompressedPayload;
    private final byte[] body;
    private final String contentEncoding;

    public ExportRequest(
            String idempotencyKey,
            byte[] uncompressedPayload,
            byte[] body,
            String contentEncoding) {
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        this.uncompressedPayload = Objects.requireNonNull(
                uncompressedPayload, "uncompressedPayload").clone();
        this.body = Objects.requireNonNull(body, "body").clone();
        if (contentEncoding != null && !"gzip".equals(contentEncoding)) {
            throw new IllegalArgumentException("Unsupported content encoding");
        }
        this.contentEncoding = contentEncoding;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public byte[] uncompressedPayload() {
        return uncompressedPayload.clone();
    }

    public byte[] body() {
        return body.clone();
    }

    public String contentEncoding() {
        return contentEncoding;
    }
}
