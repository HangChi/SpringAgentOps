package io.springagentops.starter.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@AutoConfiguration
@ConditionalOnProperty(prefix = "springagentops", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(SpringAgentOpsProperties.class)
public class SpringAgentOpsAutoConfiguration {
}
