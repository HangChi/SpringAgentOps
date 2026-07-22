package io.springagentops.trace;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HexFormat;
import java.util.UUID;

/** Local durable content adapter. Its public values never reveal filesystem locations. */
public final class LocalFileContentStore implements ContentStore {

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
            Files.write(stagedPath(stagingToken), payload.bytes());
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
