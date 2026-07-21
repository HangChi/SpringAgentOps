package io.springagentops.springai.observation;

final class TelemetryFailureBoundary {

    private TelemetryFailureBoundary() {
    }

    static void run(Runnable telemetryAction) {
        try {
            telemetryAction.run();
        }
        catch (Throwable failure) {
            rethrowIfFatal(failure);
            // Telemetry must never change the host application's behavior.
        }
    }

    static void rethrowIfFatal(Throwable failure) {
        if (failure instanceof Error fatalError && !(fatalError instanceof AssertionError)) {
            throw fatalError;
        }
    }
}
