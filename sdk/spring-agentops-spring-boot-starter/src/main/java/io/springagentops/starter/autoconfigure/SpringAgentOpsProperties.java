package io.springagentops.starter.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops")
class SpringAgentOpsProperties {

    /**
     * Whether SpringAgentOps telemetry collection and export are enabled.
     */
    private boolean enabled;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
