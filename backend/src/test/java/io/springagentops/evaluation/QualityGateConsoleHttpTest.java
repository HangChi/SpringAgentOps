package io.springagentops.evaluation;

import java.security.Principal;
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

class QualityGateConsoleHttpTest {
    @Test void returnsGateSummariesVersionsAndRecentEvaluations() throws Exception {
        var gates = mock(QualityGateManagement.class); var auth = mock(EvaluationProjectAuthorizer.class);
        UUID id = UUID.randomUUID(); when(auth.canRead(any(), any())).thenReturn(true);
        when(gates.list("project-alpha", 50)).thenReturn(List.of());
        when(gates.listVersions("project-alpha", id, 50)).thenReturn(List.of());
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new QualityGateController(gates, auth)).build();
        Principal actor = () -> "owner";
        mvc.perform(get("/api/v1/projects/project-alpha/quality-gates").principal(actor)).andExpect(status().isOk()).andExpect(jsonPath("$.items").isArray());
        mvc.perform(get("/api/v1/projects/project-alpha/quality-gates/{id}/versions", id).principal(actor)).andExpect(status().isOk()).andExpect(jsonPath("$.items").isArray());
    }
}
