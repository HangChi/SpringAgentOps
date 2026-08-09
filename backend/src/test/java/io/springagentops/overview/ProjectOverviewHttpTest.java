package io.springagentops.overview;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class ProjectOverviewHttpTest {

    private static final Instant NOW = Instant.parse("2026-08-09T08:00:00Z");

    @Test
    void returnsBoundedProjectOverviewWithoutSecretFields() throws Exception {
        ProjectOverviewQuery query = mock(ProjectOverviewQuery.class);
        when(query.load("project-alpha", Duration.ofHours(24), NOW)).thenReturn(new ProjectOverview(
                Duration.ofHours(24),
                new ProjectOverview.TraceMetrics(125, 123, 2, new BigDecimal("98.4"),
                        860L, 12480L, "4.24000000"),
                List.of(), List.of(), List.of(),
                new ProjectOverview.GitHubStatus(false, 0, List.of())));
        MockMvc mvc = standaloneSetup(new ProjectOverviewController(
                query,
                (principal, projectId) -> true,
                Clock.fixed(NOW, ZoneOffset.UTC)))
                .build();

        mvc.perform(get("/api/v1/projects/project-alpha/overview")
                        .principal(() -> "local-owner"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.window").value("PT24H"))
                .andExpect(jsonPath("$.traceMetrics.traceCount").value(125))
                .andExpect(jsonPath("$.traceMetrics.successRate").value(98.4))
                .andExpect(jsonPath("$.recentRuns").isArray())
                .andExpect(content().string(not(containsString("apiKey"))))
                .andExpect(content().string(not(containsString("secret"))));
    }

    @Test
    void rejectsWindowsLongerThanThirtyOneDays() throws Exception {
        MockMvc mvc = standaloneSetup(new ProjectOverviewController(
                mock(ProjectOverviewQuery.class),
                (principal, projectId) -> true,
                Clock.fixed(NOW, ZoneOffset.UTC)))
                .build();

        mvc.perform(get("/api/v1/projects/project-alpha/overview")
                        .param("window", "P32D")
                        .principal(() -> "local-owner"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.code").value("INVALID_WINDOW"));
    }
}
