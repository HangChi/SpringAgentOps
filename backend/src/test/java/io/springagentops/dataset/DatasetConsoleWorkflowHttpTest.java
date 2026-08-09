package io.springagentops.dataset;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class DatasetConsoleWorkflowHttpTest {

    @Test
    void datasetListAppliesServerFiltersAndReturnsABoundedCursorPage() throws Exception {
        DatasetManagement datasets = mock(DatasetManagement.class);
        DatasetManagement.DatasetFilters filters = new DatasetManagement.DatasetFilters(
                "checkout", DatasetManagement.DatasetStatus.ACTIVE, 1, null);
        DatasetManagement.DatasetSummary item = new DatasetManagement.DatasetSummary(
                UUID.fromString("11111111-1111-1111-1111-111111111111"), "project-alpha",
                "Checkout regressions", "Critical paths", DatasetManagement.DatasetStatus.ACTIVE,
                2, Instant.parse("2026-08-08T00:00:00Z"), Instant.parse("2026-08-09T00:00:00Z"));
        when(datasets.list("project-alpha", filters)).thenReturn(
                new DatasetManagement.DatasetPage(List.of(item), "opaque-next"));
        MockMvc mvc = standaloneSetup(new DatasetController(datasets, allowing()))
                .setControllerAdvice(new DatasetProblemHandler()).build();

        mvc.perform(get("/api/v1/projects/project-alpha/datasets")
                        .param("query", "checkout").param("status", "ACTIVE").param("limit", "1")
                        .principal(() -> "local-owner"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Checkout regressions"))
                .andExpect(jsonPath("$.nextCursor").value("opaque-next"));
        verify(datasets).list("project-alpha", filters);
    }

    private static DatasetProjectAuthorizer allowing() {
        return new DatasetProjectAuthorizer() {
            @Override public boolean canRead(java.security.Principal principal, String projectId) { return true; }
            @Override public boolean canWrite(java.security.Principal principal, String projectId) { return true; }
        };
    }
}
