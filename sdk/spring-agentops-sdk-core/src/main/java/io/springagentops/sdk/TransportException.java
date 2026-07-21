package io.springagentops.sdk;

public final class TransportException extends Exception {

    private static final String SAFE_MESSAGE = "ST_EXPORT_IO";

    public TransportException() {
        super(SAFE_MESSAGE);
    }

    public TransportException(Throwable cause) {
        super(SAFE_MESSAGE, cause);
    }
}
