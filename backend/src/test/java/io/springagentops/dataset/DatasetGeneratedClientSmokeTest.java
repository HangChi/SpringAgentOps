package io.springagentops.dataset;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class DatasetGeneratedClientSmokeTest {

    @Test
    void generatedClientContainsEveryDatasetOperation() throws Exception {
        Path api = Path.of("target", "generated-test-sources", "dataset-client",
                "src", "main", "java", "io", "springagentops", "generated",
                "dataset", "api", "DefaultApi.java");

        assertThat(api).exists();
        assertThat(Files.readString(api)).contains(
                "createDataset(", "listDatasets(", "updateDataset(", "archiveDataset(",
                "copyDataset(", "importDatasetVersion(", "replaceDraftDatasetCases(",
                "publishDatasetVersion(", "exportDatasetVersion(");
    }
}
