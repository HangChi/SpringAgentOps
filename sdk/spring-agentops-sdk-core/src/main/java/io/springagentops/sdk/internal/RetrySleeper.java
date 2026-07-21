package io.springagentops.sdk.internal;

import java.time.Duration;

@FunctionalInterface
public interface RetrySleeper {

    void sleep(Duration delay);
}
