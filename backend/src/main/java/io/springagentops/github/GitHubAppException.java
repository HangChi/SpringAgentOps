package io.springagentops.github;

public final class GitHubAppException extends RuntimeException {
    private final int status;
    private final String code;

    public GitHubAppException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
