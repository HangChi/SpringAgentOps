package io.springagentops.evaluation;

@FunctionalInterface
public interface AgentSecretProvider {
    char[] resolve(String secretReference);
}
