package io.springagentops.starter.autoconfigure;

final class StarterConfigurationException extends IllegalArgumentException {

    StarterConfigurationException(String code, String property) {
        super(code + ": " + property);
    }
}
