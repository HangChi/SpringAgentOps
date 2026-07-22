package io.springagentops.evaluation;

public final class AgentCallException extends Exception {
    private final String code;
    private final boolean retryable;

    public AgentCallException(String code, String message, boolean retryable) {
        super(message);
        this.code = code;
        this.retryable = retryable;
    }

    public String code() { return code; }
    public boolean retryable() { return retryable; }
}
