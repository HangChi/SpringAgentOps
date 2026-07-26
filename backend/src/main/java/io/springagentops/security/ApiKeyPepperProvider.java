package io.springagentops.security;

/** Secret-store boundary. Pepper material must never be persisted with an API key. */
public interface ApiKeyPepperProvider {
    Pepper current();
    char[] resolve(String reference);
}
