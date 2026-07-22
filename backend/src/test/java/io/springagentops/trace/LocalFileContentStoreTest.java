package io.springagentops.trace;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

final class LocalFileContentStoreTest {

    @TempDir
    private Path root;

    @Test
    void stagesFinalizesAndDeletesUsingOnlyOpaqueReferences() throws Exception {
        ContentStore store = new LocalFileContentStore(root);

        ContentStore.StagedContent staged = store.stage(
                "project-alpha",
                new ContentStore.ContentPayload(
                        "application/json",
                        "{\"prompt\":\"[REDACTED]\"}".getBytes(StandardCharsets.UTF_8)));

        assertThat(staged.reference().value()).doesNotContain("project-alpha", "\\", "/");
        assertThat(Files.walk(root).filter(Files::isRegularFile)).hasSize(1);

        store.finalizeContent(staged);
        assertThat(Files.walk(root).filter(Files::isRegularFile)).hasSize(1);
        assertThat(store.read(staged.reference()))
                .hasValueSatisfying(content -> {
                    assertThat(content.mediaType()).isEqualTo("application/json");
                    assertThat(content.bytes()).isEqualTo(
                            "{\"prompt\":\"[REDACTED]\"}".getBytes(StandardCharsets.UTF_8));
                });

        store.delete(staged.reference());
        assertThat(Files.walk(root).filter(Files::isRegularFile)).isEmpty();
        assertThat(store.read(staged.reference())).isEmpty();
    }
}
