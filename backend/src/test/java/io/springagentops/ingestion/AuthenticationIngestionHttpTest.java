package io.springagentops.ingestion;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class AuthenticationIngestionHttpTest {

    private ProjectKeyAuthenticator authenticator;
    private IdempotencyPort idempotency;
    private RedactionPolicyPort redaction;
    private TraceWritePort traceWrite;
    private AtomicInteger sideEffects;
    private MockMvc http;

    @BeforeEach
    void setUp() {
        authenticator = rawKey -> Optional.empty();
        sideEffects = new AtomicInteger();
        idempotency = new IdempotencyPort() {
            @Override
            public Reservation reserve(
                    String projectId,
                    String idempotencyKey,
                    String payloadDigest,
                    Duration retention,
                    Duration lease) {
                sideEffects.incrementAndGet();
                throw new AssertionError("idempotency must not be called");
            }

            @Override
            public void complete(String reservationId, StoredResponse response) {
                sideEffects.incrementAndGet();
            }

            @Override
            public void abandon(String reservationId) {
                sideEffects.incrementAndGet();
            }
        };
        redaction = (projectId, trace) -> {
            sideEffects.incrementAndGet();
            throw new AssertionError("redaction must not be called");
        };
        traceWrite = command -> {
            sideEffects.incrementAndGet();
            throw new AssertionError("write must not be called");
        };
        http = standaloneSetup(new TraceIngestionController(
                authenticator,
                project -> RateLimitPort.Decision.allowed(),
                idempotency,
                redaction,
                traceWrite,
                event -> { },
                new SimpleMeterRegistry(),
                IngestionProperties.defaults(),
                new ObjectMapper()))
                .build();
    }

    @Test
    void missingApiKeyReturnsSchemaValid401BeforeReadingOrWritingItems() throws Exception {
        assertUnauthorized(null);
    }

    @Test
    void rejectedApiKeyReturnsSchemaValid401WithoutRevealingTheKey() throws Exception {
        String secret = "api-key-canary-123456789";

        var result = assertUnauthorized(secret);

        org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsString())
                .doesNotContain(secret);
    }

    private org.springframework.test.web.servlet.MvcResult assertUnauthorized(String apiKey)
            throws Exception {
        var request = post(TraceIngestionController.PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "019f80b0-5d94-7c70-bb18-01cc624eae11")
                .content("{}".getBytes(StandardCharsets.UTF_8));
        if (apiKey != null) {
            request.header("X-SpringAgentOps-Api-Key", apiKey);
        }

        var result = http.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.type").value(
                        "https://springagentops.io/problems/unauthorized"))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andExpect(jsonPath("$.errors").isArray())
                .andReturn();

        org.assertj.core.api.Assertions.assertThat(sideEffects).hasValue(0);
        return result;
    }
}
