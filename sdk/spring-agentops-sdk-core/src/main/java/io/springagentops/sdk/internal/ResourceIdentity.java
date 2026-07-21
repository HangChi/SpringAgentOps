package io.springagentops.sdk.internal;

import java.util.Map;

public record ResourceIdentity(
        String serviceName,
        String environment,
        Map<String, Object> attributes) {

    public ResourceIdentity {
        attributes = Map.copyOf(attributes);
    }
}
