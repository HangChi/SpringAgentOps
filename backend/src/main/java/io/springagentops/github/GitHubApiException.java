package io.springagentops.github;

public final class GitHubApiException extends RuntimeException {
    private final int status;
    private final boolean retryable;

    public GitHubApiException(int status, String message, boolean retryable) {
        super(message);
        this.status = status;
        this.retryable = retryable;
    }

    public static GitHubApiException retryable(int status, String message) {
        return new GitHubApiException(status, message, true);
    }

    public int status() {
        return status;
    }

    public boolean retryable() {
        return retryable;
    }
}
