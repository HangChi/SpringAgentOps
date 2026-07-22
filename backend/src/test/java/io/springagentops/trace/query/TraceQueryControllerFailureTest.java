package io.springagentops.trace.query;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import io.springagentops.trace.ContentStore;
import io.springagentops.trace.query.internal.CursorCodec;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class TraceQueryControllerFailureTest {

    @Test
    void repositoryFailuresUseSafeUnifiedProblems() throws Exception {
        TraceQueryRepository repository = mock(TraceQueryRepository.class);
        when(repository.list(anyString(), any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("secret database detail"));
        when(repository.findDetail(anyString(), anyString()))
                .thenThrow(new IllegalStateException("secret database detail"));
        MockMvc http = standaloneSetup(new TraceQueryController(
                repository,
                mock(ContentStore.class),
                (principal, projectId) -> true,
                new CursorCodec("005-trace-query-test-secret-with-32-bytes".getBytes()),
                Clock.fixed(Instant.parse("2026-07-21T00:00:00Z"), ZoneOffset.UTC)))
                .build();

        http.perform(get("/api/v1/projects/project-alpha/traces")
                        .principal(() -> "user-123"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.code").value("QUERY_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Trace query is temporarily unavailable"));
        http.perform(get("/api/v1/projects/project-alpha/traces/"
                        + "4bf92f3577b34da6a3ce929d0e0e4736")
                        .principal(() -> "user-123"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("QUERY_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Trace query is temporarily unavailable"));
    }
}
