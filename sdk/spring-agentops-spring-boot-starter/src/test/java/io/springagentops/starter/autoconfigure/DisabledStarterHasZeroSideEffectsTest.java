package io.springagentops.starter.autoconfigure;

import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.internal.BatchExportWorker;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.TelemetryRuntime;
import io.springagentops.springai.observation.ChatModelObservationHandler;
import io.springagentops.springai.observation.ToolCallingObservationHandler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

final class DisabledStarterHasZeroSideEffectsTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SpringAgentOpsAutoConfiguration.class));

    @Test
    void doesNotLoadAutoConfigurationWhenTheEnablePropertyIsAbsent() {
        contextRunner.run(context ->
                org.assertj.core.api.Assertions.assertThat(context)
                        .doesNotHaveBean(SpringAgentOpsAutoConfiguration.class)
                        .doesNotHaveBean(TraceTransport.class)
                        .doesNotHaveBean(BoundedTelemetryQueue.class)
                        .doesNotHaveBean(BatchExportWorker.class)
                        .doesNotHaveBean(TelemetryRuntime.class)
                        .doesNotHaveBean(ChatModelObservationHandler.class)
                        .doesNotHaveBean(ToolCallingObservationHandler.class));
    }
}
