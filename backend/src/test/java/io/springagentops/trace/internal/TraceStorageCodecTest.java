package io.springagentops.trace.internal;

import java.nio.ByteBuffer;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class TraceStorageCodecTest {

    @Test
    void internalIdentifiersAreUuidVersion7WithRfc4122Variant() {
        byte[] bytes = TraceStorageCodec.uuid();
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        UUID value = new UUID(buffer.getLong(), buffer.getLong());

        assertThat(value.version()).isEqualTo(7);
        assertThat(value.variant()).isEqualTo(2);
    }
}
