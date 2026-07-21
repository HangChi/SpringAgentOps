package io.springagentops.sdk.internal;

import java.security.SecureRandom;
import java.util.HexFormat;

import io.springagentops.sdk.TelemetryIdGenerator;

public final class SecureTelemetryIdGenerator implements TelemetryIdGenerator {

    private static final HexFormat HEX = HexFormat.of();

    private final SecureRandom random = new SecureRandom();

    @Override
    public String newTraceId() {
        return nextHex(16);
    }

    @Override
    public String newSpanId() {
        return nextHex(8);
    }

    @Override
    public String newIdempotencyKey() {
        return nextHex(16);
    }

    private String nextHex(int byteCount) {
        byte[] bytes = new byte[byteCount];
        do {
            random.nextBytes(bytes);
        }
        while (allZero(bytes));
        return HEX.formatHex(bytes);
    }

    private static boolean allZero(byte[] bytes) {
        for (byte value : bytes) {
            if (value != 0) {
                return false;
            }
        }
        return true;
    }
}
