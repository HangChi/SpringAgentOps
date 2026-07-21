package io.springagentops.starter.autoconfigure;

import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.internal.DefaultContentRedactor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnProperty(prefix = "springagentops", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(SpringAgentOpsProperties.class)
public class SpringAgentOpsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(ContentRedactor.class)
    ContentRedactor contentRedactor(SpringAgentOpsProperties properties) {
        return new DefaultContentRedactor(properties.getCapture().getRedaction().toRules());
    }
}
