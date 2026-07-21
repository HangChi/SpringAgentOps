package io.springagentops.springai.observation;

final class TelemetryFailureBoundary {

    private TelemetryFailureBoundary() {
    }

    static void run(Runnable telemetryAction) {
        try {
            telemetryAction.run();
        }
        catch (VirtualMachineError | ThreadDeath fatalError) {
            throw fatalError;
        }
        catch (Throwable ignored) {
            // Telemetry must never change the host application's behavior.
        }
    }
}
