package io.springagentops.springai.observation;

import io.micrometer.observation.Observation;

final class ObservationStatusMapper {

    private ObservationStatusMapper() {
    }

    static MappedStatus from(Observation.Context context) {
        Throwable error = context.getError();
        if (error == null) {
            return new MappedStatus("OK", null);
        }
        return new MappedStatus("ERROR", error.getClass().getName());
    }

    record MappedStatus(String code, String errorType) {
    }
}
