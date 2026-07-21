package io.springagentops.sdk;

@FunctionalInterface
public interface ContentRedactor {

    RedactionResult redact(ContentCandidate candidate);
}
