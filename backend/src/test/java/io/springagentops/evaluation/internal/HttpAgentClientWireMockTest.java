package io.springagentops.evaluation.internal;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.springagentops.evaluation.AgentCallException;
import io.springagentops.evaluation.AgentClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class HttpAgentClientWireMockTest {
    private WireMockServer server;
    private AtomicReference<byte[]> stored;
    private HttpAgentClient client;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        stored = new AtomicReference<>();
        client = new HttpAgentClient(JsonMapper.builder().build(), reference -> "token".toCharArray(),
                (project, run, caseId, attempt, mediaType, payload) -> {
                    stored.set(payload);
                    return "output://" + attempt;
                }, Clock.systemUTC());
    }

    @AfterEach
    void tearDown() { server.stop(); }

    @Test
    void invokesAgentWithoutFollowingRedirectsAndStoresBoundedOutput() throws Exception {
        server.stubFor(post("/invoke").willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"output\":{\"answer\":42},\"traceId\":\"trace-1\",\"tokens\":7,"
                        + "\"inputTokens\":3,\"outputTokens\":4,\"costMicros\":9,\"currency\":\"USD\","
                        + "\"toolErrorCount\":1,\"toolCalls\":[{\"name\":\"search\"},\"answer\"]}")));
        AgentClient.Response response = client.invoke(request("/invoke", 1024));
        assertThat(response.outputReference()).startsWith("output://");
        assertThat(response.evaluatorInput().path("answer").asInt()).isEqualTo(42);
        assertThat(response.tokens()).isEqualTo(7);
        assertThat(response.inputTokens()).isEqualTo(3);
        assertThat(response.outputTokens()).isEqualTo(4);
        assertThat(response.currency()).isEqualTo("USD");
        assertThat(response.toolErrorCount()).isEqualTo(1);
        assertThat(response.toolCalls()).extracting(io.springagentops.evaluation.EvaluatorInput.ToolCall::name)
                .containsExactly("search", "answer");
        assertThat(stored.get()).isNotEmpty();

        server.stubFor(post("/redirect").willReturn(aResponse().withStatus(302).withHeader("Location", "/target")));
        server.stubFor(post("/target").willReturn(aResponse().withStatus(200).withBody("{}")));
        assertThatThrownBy(() -> client.invoke(request("/redirect", 1024)))
                .isInstanceOf(AgentCallException.class)
                .extracting(error -> ((AgentCallException) error).code()).isEqualTo("AGENT_REJECTED");
        server.verify(0, postRequestedFor(urlEqualTo("/target")));
    }

    @Test
    void responseLimitIsEnforcedWhileStreaming() {
        server.stubFor(post("/large").willReturn(aResponse().withStatus(200).withBody("{\"output\":\"too-large\"}")));
        assertThatThrownBy(() -> client.invoke(request("/large", 8)))
                .isInstanceOf(AgentCallException.class)
                .extracting(error -> ((AgentCallException) error).code()).isEqualTo("RESPONSE_LIMIT_EXCEEDED");
        assertThat(stored.get()).isNull();
    }

    private AgentClient.Request request(String path, int limit) {
        return new AgentClient.Request("project-alpha", UUID.randomUUID(), "case-1", UUID.randomUUID().toString(),
                URI.create("http://localhost:" + server.port() + path), "vault://agent",
                JsonMapper.builder().build().createObjectNode(), Duration.ofSeconds(2), limit);
    }
}
