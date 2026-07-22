package io.springagentops.trace;

import java.util.Optional;

/** Stores already-redacted captured content behind opaque, location-free references. */
public interface ContentStore {

    StagedContent stage(String projectId, ContentPayload payload);

    void finalizeContent(StagedContent staged);

    void discard(StagedContent staged);

    void delete(ContentReference reference);

    Optional<ContentObject> read(ContentReference reference);

    record ContentPayload(String mediaType, byte[] bytes) {
        public ContentPayload {
            if (mediaType == null || mediaType.isBlank()) {
                throw new IllegalArgumentException("mediaType is required");
            }
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }

    record ContentReference(String value) {
        public ContentReference {
            if (value == null || !value.matches("[0-9a-f]{32}")) {
                throw new IllegalArgumentException("invalid opaque content reference");
            }
        }
    }

    record ContentObject(String mediaType, byte[] bytes) {
        public ContentObject {
            if (mediaType == null || mediaType.isBlank()) {
                throw new IllegalArgumentException("mediaType is required");
            }
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }

    record StagedContent(ContentReference reference, String stagingToken) {
        public StagedContent {
            if (reference == null || stagingToken == null
                    || !stagingToken.matches("[0-9a-f]{32}")) {
                throw new IllegalArgumentException("invalid staged content");
            }
        }
    }
}
