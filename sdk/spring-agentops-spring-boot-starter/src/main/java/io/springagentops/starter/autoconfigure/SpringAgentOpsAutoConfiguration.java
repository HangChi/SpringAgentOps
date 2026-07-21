package io.springagentops.starter.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@AutoConfiguration
@ConditionalOnProperty(prefix = "springagentops", name = "enabled", havingValue = "true")
public class SpringAgentOpsAutoConfiguration {
}
