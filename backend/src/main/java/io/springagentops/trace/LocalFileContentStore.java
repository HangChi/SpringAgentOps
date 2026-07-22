package io.springagentops.trace;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/** Local durable content adapter. Its public values never reveal filesystem locations. */
public final class LocalFileContentStore implements ContentStore {

    private static final int FILE_MAGIC = 0x53414f43;
    private static final int MAX_CONTENT_BYTES = 64 * 1024 * 1024;

    private final Path stagingRoot;
    private final Path contentRoot;

    public LocalFileContentStore(Path root) {
        Path normalized = root.toAbsolutePath().normalize();
        this.stagingRoot = normalized.resolve("staged");
        this.contentRoot = normalized.resolve("content");
        try {
            Files.createDirectories(stagingRoot);
            Files.createDirectories(contentRoot);
        }
        catch (IOException exception) {
            throw new ContentStoreException("cannot initialize content store", exception);
        }
    }

    @Override
    public StagedContent stage(String projectId, ContentPayload payload) {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("projectId is required");
        }
        String reference = randomToken();
        String stagingToken = randomToken();
        try {
            try (DataOutputStream output = new DataOutputStream(
                    Files.newOutputStream(stagedPath(stagingToken)))) {
                byte[] bytes = payload.bytes();
                output.writeInt(FILE_MAGIC);
                output.writeUTF(payload.mediaType());
                output.writeInt(bytes.length);
                output.write(bytes);
            }
            return new StagedContent(new ContentReference(reference), stagingToken);
        }
        catch (IOException exception) {
            throw new ContentStoreException("cannot stage content", exception);
        }
    }

    @Override
    public void finalizeContent(StagedContent staged) {
        Path source = stagedPath(staged.stagingToken());
        Path target = contentPath(staged.reference());
        if (Files.exists(target) && !Files.exists(source)) {
            return;
        }
        try {
            try {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException exception) {
                Files.move(source, target);
            }
        }
        catch (IOException exception) {
            throw new ContentStoreException("cannot finalize content", exception);
        }
    }

    @Override
    public void delete(ContentReference reference) {
        try {
            Files.deleteIfExists(contentPath(reference));
        }
        catch (IOException exception) {
            throw new ContentStoreException("cannot delete content", exception);
        }
    }

    @Override
    public Optional<ContentObject> read(ContentReference reference) {
        Path path = contentPath(reference);
        if (!Files.exists(path)) {
            return Optional.empty();
        }
        try (DataInputStream input = new DataInputStream(Files.newInputStream(path))) {
            if (input.readInt() != FILE_MAGIC) {
                throw new ContentStoreException("content object has invalid format", null);
            }
            String mediaType = input.readUTF();
            int length = input.readInt();
            if (length < 0 || length > MAX_CONTENT_BYTES) {
                throw new ContentStoreException("content object length is invalid", null);
            }
            byte[] bytes = input.readNBytes(length);
            if (bytes.length != length || input.read() != -1) {
                throw new ContentStoreException("content object is truncated or has trailing data", null);
            }
            return Optional.of(new ContentObject(mediaType, bytes));
        }
        catch (IOException exception) {
            throw new ContentStoreException("cannot read content", exception);
        }
    }

    @Override
    public void discard(StagedContent staged) {
        try {
            Files.deleteIfExists(stagedPath(staged.stagingToken()));
        }
        catch (IOException exception) {
            throw new ContentStoreException("cannot discard staged content", exception);
        }
    }

    private Path stagedPath(String token) {
        return stagingRoot.resolve(token + ".stage");
    }

    private Path contentPath(ContentReference reference) {
        return contentRoot.resolve(reference.value() + ".content");
    }

    private static String randomToken() {
        UUID value = UUID.randomUUID();
        byte[] bytes = new byte[16];
        putLong(bytes, 0, value.getMostSignificantBits());
        putLong(bytes, 8, value.getLeastSignificantBits());
        return HexFormat.of().formatHex(bytes);
    }

    private static void putLong(byte[] target, int offset, long value) {
        for (int index = 7; index >= 0; index--) {
            target[offset + index] = (byte) value;
            value >>>= 8;
        }
    }

    public static final class ContentStoreException extends RuntimeException {
        public ContentStoreException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
