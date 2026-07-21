package io.springagentops.sdk.internal;

@FunctionalInterface
interface QueueDiagnostics {

    void dropped(QueueDropReason reason);

    static QueueDiagnostics noOp() {
        return reason -> {
        };
    }
}
