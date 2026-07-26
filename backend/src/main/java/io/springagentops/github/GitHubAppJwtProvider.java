package io.springagentops.github;

@FunctionalInterface
public interface GitHubAppJwtProvider {
    String createJwt();
}
