package io.springagentops.starter.autoconfigure;

import java.time.Clock;
import java.util.Map;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.TraceTransport;
import io.springagentops.sdk.internal.BatchExportWorker;
import io.springagentops.sdk.internal.BatchLimits;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.DefaultContentRedactor;
import io.springagentops.sdk.internal.HttpTraceTransport;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.RetryPolicy;
import io.springagentops.sdk.internal.SecureTelemetryIdGenerator;
import io.springagentops.sdk.internal.TelemetryRuntime;
import io.springagentops.sdk.internal.TraceBatchAssembler;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import io.springagentops.springai.observation.ChatModelObservationHandler;
import io.springagentops.springai.observation.ObservationContentMapper;
import io.springagentops.springai.observation.ToolCallingObservationHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

@AutoConfiguration
@ConditionalOnClass(ChatModelObservationHandler.class)
@ConditionalOnProperty(prefix = "springagentops", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(SpringAgentOpsProperties.class)
public class SpringAgentOpsAutoConfiguration {

    @Bean
    StarterConfigurationValidator.ValidatedConfiguration starterConfiguration(
            SpringAgentOpsProperties properties,
            Environment environment) {
        return StarterConfigurationValidator.validate(properties, environment);
    }

    @Bean
    BoundedTelemetryQueue completedSpanQueue(
            StarterConfigurationValidator.ValidatedConfiguration configuration,
            ObjectProvider<MeterRegistry> meterRegistries) {
        MeterRegistry registry = meterRegistries.getIfAvailable();
        if (registry == null) {
            return new BoundedTelemetryQueue(
                    configuration.queueCapacity(), configuration.queueFullPolicy());
        }
        return new BoundedTelemetryQueue(
                configuration.queueCapacity(), configuration.queueFullPolicy(), registry);
    }

    @Bean
    @ConditionalOnMissingBean(ContentRedactor.class)
    ContentRedactor contentRedactor(
            SpringAgentOpsProperties properties,
            StarterConfigurationValidator.ValidatedConfiguration configuration) {
        return new DefaultContentRedactor(properties.getCapture().getRedaction().toRules());
    }

    @Bean
    @ConditionalOnMissingBean(TraceTransport.class)
    TraceTransport traceTransport(
            StarterConfigurationValidator.ValidatedConfiguration configuration) {
        return new HttpTraceTransport(
                configuration.endpoint(), configuration.apiKey());
    }

    @Bean
    @ConditionalOnMissingBean(TelemetryIdGenerator.class)
    TelemetryIdGenerator telemetryIdGenerator() {
        return new SecureTelemetryIdGenerator();
    }

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock telemetryClock() {
        return Clock.systemUTC();
    }

    @Bean
    TraceBatchJsonSerializer traceBatchJsonSerializer() {
        return new TraceBatchJsonSerializer("springagentops-java", "0.0.1");
    }

    @Bean
    ResourceIdentity resourceIdentity(
            StarterConfigurationValidator.ValidatedConfiguration configuration) {
        return new ResourceIdentity(
                configuration.serviceName(), configuration.environment(), Map.of());
    }

    @Bean
    BatchLimits batchLimits(
            StarterConfigurationValidator.ValidatedConfiguration configuration) {
        return new BatchLimits(configuration.maxTraces(), configuration.maxSpans());
    }

    @Bean
    TraceBatchAssembler traceBatchAssembler(
            BoundedTelemetryQueue queue,
            TraceBatchJsonSerializer serializer,
            ResourceIdentity resource,
            TelemetryIdGenerator idGenerator,
            BatchLimits limits) {
        return new TraceBatchAssembler(
                queue, serializer, resource, idGenerator, limits);
    }

    @Bean
    RetryPolicy retryPolicy(
            StarterConfigurationValidator.ValidatedConfiguration configuration) {
        return new RetryPolicy(
                configuration.maxAttempts(),
                configuration.initialBackoff(),
                configuration.maxBackoff(),
                configuration.jitter());
    }

    @Bean
    BatchExportWorker batchExportWorker(
            TraceBatchAssembler assembler,
            TraceTransport transport,
            RetryPolicy retryPolicy,
            StarterConfigurationValidator.ValidatedConfiguration configuration) {
        return new BatchExportWorker(
                assembler,
                transport,
                retryPolicy,
                configuration.gzip(),
                delay -> {
                    try {
                        Thread.sleep(delay);
                    }
                    catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("ST_EXPORT_INTERRUPTED");
                    }
                });
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    TelemetryRuntime telemetryRuntime(
            BoundedTelemetryQueue queue,
            BatchExportWorker worker,
            StarterConfigurationValidator.ValidatedConfiguration configuration,
            Clock clock) {
        return new TelemetryRuntime(
                queue,
                worker,
                configuration.interval(),
                configuration.shutdownTimeout(),
                clock);
    }

    @Bean
    ObservationContentMapper observationContentMapper(
            ContentRedactor redactor,
            StarterConfigurationValidator.ValidatedConfiguration configuration) {
        return configuration.captureContent()
                ? ObservationContentMapper.enabled(redactor)
                : ObservationContentMapper.disabled();
    }

    @Bean
    ChatModelObservationHandler chatModelObservationHandler(
            BoundedTelemetryQueue queue,
            TelemetryIdGenerator idGenerator,
            Clock clock,
            ObservationContentMapper contentMapper,
            ObjectProvider<Tracer> tracers) {
        return new ChatModelObservationHandler(
                queue,
                idGenerator,
                clock,
                contentMapper,
                tracers.getIfAvailable(() -> Tracer.NOOP));
    }

    @Bean
    ToolCallingObservationHandler toolCallingObservationHandler(
            BoundedTelemetryQueue queue,
            TelemetryIdGenerator idGenerator,
            Clock clock,
            ObservationContentMapper contentMapper,
            ObjectProvider<Tracer> tracers) {
        return new ToolCallingObservationHandler(
                queue,
                idGenerator,
                clock,
                contentMapper,
                tracers.getIfAvailable(() -> Tracer.NOOP));
    }
}
