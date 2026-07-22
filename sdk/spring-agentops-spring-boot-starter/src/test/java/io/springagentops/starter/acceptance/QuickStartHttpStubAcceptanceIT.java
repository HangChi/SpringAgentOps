package io.springagentops.starter.acceptance;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.springagentops.springai.observation.ChatModelObservationHandler;
import io.springagentops.springai.observation.ToolCallingObservationHandler;
import io.springagentops.starter.autoconfigure.SpringAgentOpsAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.observation.ChatModelObservationDocumentation;
import org.springframework.ai.chat.observation.DefaultChatModelObservationConvention;
import org.springframework.ai.chat.prompt.DefaultChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.observation.DefaultToolCallingObservationConvention;
import org.springframework.ai.tool.observation.ToolCallingObservationContext;
import org.springframework.ai.tool.observation.ToolCallingObservationDocumentation;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

final class QuickStartHttpStubAcceptanceIT {

    private static final String CHAT_INPUT_CANARY = "quickstart-chat-input-canary";
    private static final String CHAT_OUTPUT_CANARY = "quickstart-chat-output-canary";
    private static final String TOOL_ARGUMENT_CANARY = "quickstart-tool-argument-canary";
    private static final String TOOL_RESULT_CANARY = "quickstart-tool-result-canary";

    @Test
    void completedChatModelExportsSchemaValidModelSpanThroughHttp() throws Exception {
        try (QuickStartHttpStub stub = QuickStartHttpStub.start()) {
            runner(stub).run(context -> {
                assertThat(context.getStartupFailure()).isNull();
                ObservationRegistry registry = ObservationRegistry.create();
                registry.observationConfig().observationHandler(
                        context.getBean(ChatModelObservationHandler.class));

                observeChat(registry, "hello", "world");

                QuickStartHttpStub.RecordedRequest request = stub.awaitRequest();
                JsonNode payload = QuickStartHttpStub.assertSchemaValid(request.body());
                JsonNode span = payload.at("/traces/0/spans/0");
                assertThat(request.contentEncoding()).isEqualTo("gzip");
                assertThat(request.apiKeyHeaderPresent()).isTrue();
                assertThat(request.idempotencyKey()).isNotBlank();
                assertThat(span.path("type").asText()).isEqualTo("MODEL");
                assertThat(span.path("status").path("code").asText()).isEqualTo("OK");
                assertThat(span.at("/attributes/gen_ai.request.model").asText())
                        .isEqualTo("quickstart-model");
                assertThat(span.at("/attributes/gen_ai.usage.input_tokens").asInt())
                        .isEqualTo(21);
                assertThat(span.at("/attributes/gen_ai.usage.output_tokens").asInt())
                        .isEqualTo(8);
            });
        }
    }

    @Test
    void failedToolPreservesBusinessExceptionAndExportsErrorSpan() throws Exception {
        try (QuickStartHttpStub stub = QuickStartHttpStub.start()) {
            runner(stub).run(context -> {
                assertThat(context.getStartupFailure()).isNull();
                ObservationRegistry registry = ObservationRegistry.create();
                registry.observationConfig().observationHandler(
                        context.getBean(ToolCallingObservationHandler.class));
                QuickStartBusinessException businessFailure =
                        new QuickStartBusinessException("quickstart-business-canary");

                Throwable thrown = catchThrowable(
                        () -> observeFailedTool(registry, businessFailure));

                assertThat(thrown).isSameAs(businessFailure);
                JsonNode payload = QuickStartHttpStub.assertSchemaValid(
                        stub.awaitRequest().body());
                JsonNode span = payload.at("/traces/0/spans/0");
                assertThat(span.path("type").asText()).isEqualTo("TOOL");
                assertThat(span.path("status").path("code").asText())
                        .isEqualTo("ERROR");
                assertThat(span.path("error").path("type").asText())
                        .isEqualTo(QuickStartBusinessException.class.getName());
                assertThat(span.toString()).doesNotContain("quickstart-business-canary");
            });
        }
    }

    @Test
    void defaultCaptureExportsNoModelOrToolContent() throws Exception {
        try (QuickStartHttpStub stub = QuickStartHttpStub.start()) {
            runner(stub).run(context -> {
                assertThat(context.getStartupFailure()).isNull();
                ObservationRegistry registry = ObservationRegistry.create();
                registry.observationConfig()
                        .observationHandler(context.getBean(ChatModelObservationHandler.class))
                        .observationHandler(context.getBean(ToolCallingObservationHandler.class));

                observeChat(registry, CHAT_INPUT_CANARY, CHAT_OUTPUT_CANARY);
                observeSuccessfulTool(registry, TOOL_ARGUMENT_CANARY, TOOL_RESULT_CANARY);

                List<JsonNode> spans = new ArrayList<>();
                StringBuilder exported = new StringBuilder();
                for (QuickStartHttpStub.RecordedRequest request : stub.awaitSpanCount(2)) {
                    JsonNode payload = QuickStartHttpStub.assertSchemaValid(request.body());
                    exported.append(payload);
                    payload.path("traces").forEach(trace -> trace.path("spans")
                            .forEach(spans::add));
                }

                assertThat(spans).hasSize(2);
                assertThat(spans).allSatisfy(span -> {
                    assertThat(span.at("/input/state").asText())
                            .isEqualTo("NOT_CAPTURED");
                    assertThat(span.at("/output/state").asText())
                            .isEqualTo("NOT_CAPTURED");
                });
                assertThat(exported).doesNotContain(
                        CHAT_INPUT_CANARY,
                        CHAT_OUTPUT_CANARY,
                        TOOL_ARGUMENT_CANARY,
                        TOOL_RESULT_CANARY);
            });
        }
    }

    private static ApplicationContextRunner runner(QuickStartHttpStub stub) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        SpringAgentOpsAutoConfiguration.class))
                .withPropertyValues(
                        "springagentops.enabled=true",
                        "springagentops.endpoint=" + stub.endpoint(),
                        "springagentops.api-key=quickstart-fake-key-123456",
                        "springagentops.environment=development",
                        "springagentops.service-name=quickstart-service",
                        "springagentops.export.interval=100ms",
                        "springagentops.shutdown-timeout=1s");
    }

    private static void observeChat(
            ObservationRegistry registry, String input, String output) {
        DefaultChatOptions options = new DefaultChatOptions();
        options.setModel("quickstart-model");
        ChatModelObservationContext context = ChatModelObservationContext.builder()
                .prompt(new Prompt(input, options))
                .provider("quickstart")
                .build();
        Observation observation = ChatModelObservationDocumentation.CHAT_MODEL_OPERATION
                .observation(
                        null,
                        new DefaultChatModelObservationConvention(),
                        () -> context,
                        registry)
                .start();
        context.setResponse(new ChatResponse(
                List.of(new Generation(new AssistantMessage(output))),
                ChatResponseMetadata.builder()
                        .model("quickstart-model")
                        .usage(new DefaultUsage(21, 8, 29))
                        .build()));
        observation.stop();
    }

    private static void observeFailedTool(
            ObservationRegistry registry,
            QuickStartBusinessException businessFailure) throws QuickStartBusinessException {
        ToolCallingObservationContext context = toolContext(TOOL_ARGUMENT_CANARY);
        Observation observation = ToolCallingObservationDocumentation.TOOL_CALL.observation(
                null,
                new DefaultToolCallingObservationConvention(),
                () -> context,
                registry);
        observation.observeChecked(
                (Observation.CheckedRunnable<QuickStartBusinessException>) () -> {
                    throw businessFailure;
                });
    }

    private static void observeSuccessfulTool(
            ObservationRegistry registry, String arguments, String result) {
        ToolCallingObservationContext context = toolContext(arguments);
        Observation observation = ToolCallingObservationDocumentation.TOOL_CALL.observation(
                null,
                new DefaultToolCallingObservationConvention(),
                () -> context,
                registry)
                .start();
        context.setToolCallResult(result);
        observation.stop();
    }

    private static ToolCallingObservationContext toolContext(String arguments) {
        ToolDefinition definition = ToolDefinition.builder()
                .name("quickstart_tool")
                .description("Quick Start acceptance tool")
                .inputSchema("{\"type\":\"object\"}")
                .build();
        return ToolCallingObservationContext.builder()
                .toolDefinition(definition)
                .toolCallArguments(arguments)
                .build();
    }

    private static final class QuickStartBusinessException extends RuntimeException {

        private QuickStartBusinessException(String message) {
            super(message);
        }
    }
}
