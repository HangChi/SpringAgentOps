package io.springagentops.ingestion.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

import io.springagentops.ingestion.IngestionProperties;
import jakarta.servlet.http.HttpServletRequest;

/** Counts transport and decompressed bytes without ever allocating an unbounded body. */
public final class BoundedRequestBodyReader {

    private final IngestionProperties limits;

    public BoundedRequestBodyReader(IngestionProperties limits) {
        this.limits = limits;
    }

    public byte[] read(HttpServletRequest request, boolean gzip) throws IOException {
        long declared = request.getContentLengthLong();
        int transportLimit = gzip
                ? limits.maxCompressedBytes() : limits.maxDecompressedBytes();
        if (declared > transportLimit) {
            throw tooLarge(gzip);
        }
        byte[] transport = readBounded(request.getInputStream(), transportLimit, gzip);
        if (!gzip) {
            return transport;
        }
        try (GZIPInputStream decompressed = new GZIPInputStream(
                new ByteArrayInputStream(transport))) {
            return readBounded(decompressed, limits.maxDecompressedBytes(), false);
        }
        catch (PayloadTooLargeException exception) {
            throw exception;
        }
        catch (IOException exception) {
            throw new MalformedGzipException(exception);
        }
    }

    private static byte[] readBounded(InputStream input, int limit, boolean compressed)
            throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(limit, 8192));
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) >= 0) {
            total += read;
            if (total > limit) {
                throw tooLarge(compressed);
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static PayloadTooLargeException tooLarge(boolean compressed) {
        return new PayloadTooLargeException(compressed
                ? "COMPRESSED_PAYLOAD_TOO_LARGE"
                : "DECOMPRESSED_PAYLOAD_TOO_LARGE");
    }

    public static final class PayloadTooLargeException extends IOException {
        private final String code;

        private PayloadTooLargeException(String code) {
            super(code);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    public static final class MalformedGzipException extends IOException {
        private MalformedGzipException(IOException cause) {
            super("INVALID_GZIP", cause);
        }
    }
}
