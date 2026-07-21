package io.springagentops.sdk.internal;

@FunctionalInterface
interface QueueDiagnostics {

    void dropped(QueueDropReason reason, int count);

    default void dropped(QueueDropReason reason) {
        dropped(reason, 1);
    }

    static QueueDiagnostics noOp() {
        return (reason, count) -> {
        };
    }
}
