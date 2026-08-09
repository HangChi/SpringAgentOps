package io.springagentops.evaluation;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BaselineComparisonConsoleHttpTest {
    @Test
    void listsTheAuthorizedProjectsComparisonsAsABoundedPage() throws Exception {
        var management = mock(BaselineComparisonManagement.class);
        var authorizer = mock(EvaluationProjectAuthorizer.class);
        UUID id = UUID.randomUUID();
        when(authorizer.canRead(any(), any())).thenReturn(true);
        when(management.listComparisons("project-alpha", 1, null)).thenReturn(
                new BaselineComparisonManagement.ComparisonPage(List.of(
                        new BaselineComparisonManagement.ComparisonSummary(id, "project-alpha", UUID.randomUUID(),
                                "main", UUID.randomUUID(), UUID.randomUUID(), "REGRESSED", Instant.now())), "next"));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new BaselineComparisonController(management, authorizer)).build();
        Principal principal = () -> "owner";
        mvc.perform(get("/api/v1/projects/project-alpha/evaluation-comparisons").param("limit", "1").principal(principal))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].projectId").value("project-alpha"))
                .andExpect(jsonPath("$.nextCursor").value("next"));
    }
}
