package io.springagentops.sdk.internal;

@FunctionalInterface
public interface CompletedSpanSink {

    void accept(CompletedSpanRecord record);
}
