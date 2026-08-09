package io.springagentops.runtime;

import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.springagentops.ingestion.IngestionEventPort;
import io.springagentops.ingestion.IngestionProperties;
import io.springagentops.ingestion.ProjectKeyAuthenticator;
import io.springagentops.ingestion.RateLimitPort;
import io.springagentops.ingestion.RedactionPolicyPort;
import io.springagentops.security.ApiKeyPepperProvider;
import io.springagentops.security.ApiKeyService;
import io.springagentops.security.ApiKeyProjectAuthenticator;
import io.springagentops.security.CompositeProjectKeyAuthenticator;
import io.springagentops.security.Pepper;
import io.springagentops.security.ProjectSlugDirectory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Explicit local-only wiring for the Compose Quick Start.
 *
 * <p>This profile deliberately uses one Project and one environment-injected key. It is not a
 * production identity provider, and it keeps captured model/tool content disabled.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "springagentops.local.enabled", havingValue = "true")
public class LocalRuntimeConfiguration {

    @Bean
    @Primary
    ProjectKeyAuthenticator localProjectKeyAuthenticator(
            @Value("${springagentops.local.api-key}") String apiKey,
            @Value("${springagentops.local.project-id}") String projectId,
            ApiKeyService apiKeys, ProjectSlugDirectory slugs) {
        ProjectKeyAuthenticator quickStart = candidate -> apiKey.equals(candidate)
                ? Optional.of(new ProjectKeyAuthenticator.AuthenticatedProject(projectId))
                : Optional.empty();
        return new CompositeProjectKeyAuthenticator(java.util.List.of(quickStart,
                new ApiKeyProjectAuthenticator(apiKeys, slugs)));
    }

    @Bean
    ApiKeyPepperProvider localApiKeyPepper(
            @Value("${springagentops.security.api-key-pepper:${springagentops.local.api-key}}") String value) {
        return new ApiKeyPepperProvider() {
            public Pepper current() { return new Pepper("local-v1", value.toCharArray()); }
            public char[] resolve(String reference) { return "local-v1".equals(reference) ? value.toCharArray() : null; }
        };
    }

    @Bean
    @Primary
    RedactionPolicyPort localContentDisabledPolicy() {
        return (projectId, trace) -> new RedactionPolicyPort.Redacted(removeContent(trace));
    }

    @Bean
    RateLimitPort localRateLimit() {
        return project -> RateLimitPort.Decision.allowed();
    }

    @Bean
    IngestionEventPort localIngestionEvents() {
        return event -> { };
    }

    @Bean
    IngestionProperties localIngestionProperties() {
        return IngestionProperties.defaults();
    }

    @Bean
    MeterRegistry localMeterRegistry() {
        return new SimpleMeterRegistry();
    }

    private static JsonNode removeContent(JsonNode trace) {
        JsonNode safe = trace.deepCopy();
        for (JsonNode span : safe.path("spans")) {
            if (span instanceof ObjectNode object) {
                object.set("input", notCaptured(object));
                object.set("output", notCaptured(object));
            }
        }
        return safe;
    }

    private static ObjectNode notCaptured(ObjectNode owner) {
        ObjectNode content = owner.objectNode();
        content.put("state", "NOT_CAPTURED");
        return content;
    }
}
