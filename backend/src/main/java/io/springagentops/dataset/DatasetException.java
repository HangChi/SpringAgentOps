package io.springagentops.dataset;

import java.util.List;

public final class DatasetException extends RuntimeException {

    private final int status;
    private final String code;
    private final List<DatasetJsonlCodec.LineError> errors;
    private final int totalErrors;

    public DatasetException(int status, String code, String message) {
        this(status, code, message, List.of(), 0);
    }

    public DatasetException(
            int status,
            String code,
            String message,
            List<DatasetJsonlCodec.LineError> errors,
            int totalErrors) {
        super(message);
        this.status = status;
        this.code = code;
        this.errors = List.copyOf(errors);
        this.totalErrors = totalErrors;
    }

    public int status() { return status; }
    public String code() { return code; }
    public List<DatasetJsonlCodec.LineError> errors() { return errors; }
    public int totalErrors() { return totalErrors; }
}
