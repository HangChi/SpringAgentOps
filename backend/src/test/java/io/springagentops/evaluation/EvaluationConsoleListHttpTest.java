package io.springagentops.evaluation;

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

final class EvaluationConsoleListHttpTest {

    @Test
    void runListFiltersBySuiteAndStatusAndReturnsABoundedPage() throws Exception {
        EvaluationManagement evaluations = mock(EvaluationManagement.class);
        UUID suiteId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        EvaluationManagement.RunFilters filters = new EvaluationManagement.RunFilters(
                suiteId, EvaluationManagement.RunStatus.COMPLETED, 1, null);
        EvaluationManagement.Run run = new EvaluationManagement.Run(
                UUID.fromString("22222222-2222-2222-2222-222222222222"), "project-alpha", suiteId,
                new EvaluationManagement.Snapshot(1,
                        UUID.fromString("33333333-3333-3333-3333-333333333333"),
                        "http://agent:8090/evaluate", List.of(),
                        new EvaluationManagement.Limits(1, 30, 1, 1024, 0, 0, 0)),
                EvaluationManagement.RunStatus.COMPLETED, false,
                new EvaluationManagement.Progress(1, 0, 0, 1, 0, 0, 0), null,
                Instant.parse("2026-08-09T00:00:00Z"), Instant.parse("2026-08-09T00:00:01Z"),
                Instant.parse("2026-08-09T00:00:02Z"));
        when(evaluations.listRuns("project-alpha", filters)).thenReturn(
                new EvaluationManagement.RunPage(List.of(run), "run-next"));
        MockMvc mvc = standaloneSetup(new EvaluationController(evaluations, allowing()))
                .setControllerAdvice(new EvaluationProblemHandler()).build();

        mvc.perform(get("/api/v1/projects/project-alpha/evaluation-runs")
                        .param("suiteId", suiteId.toString()).param("status", "COMPLETED")
                        .param("limit", "1").principal(() -> "local-owner"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.nextCursor").value("run-next"));
        verify(evaluations).listRuns("project-alpha", filters);
    }

    private static EvaluationProjectAuthorizer allowing() {
        return new EvaluationProjectAuthorizer() {
            @Override public boolean canRead(java.security.Principal principal, String projectId) { return true; }
            @Override public boolean canWrite(java.security.Principal principal, String projectId) { return true; }
        };
    }
}
