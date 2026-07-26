package io.springagentops.security;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("springagentops.security")
public final class SecurityProperties {

    private List<String> allowedOrigins = new ArrayList<>();
    private List<String> bootstrapAllowedSubjects = new ArrayList<>();
    private List<String> bootstrapAllowedEmails = new ArrayList<>();
    private String contentSecurityPolicy =
            "default-src 'self'; frame-ancestors 'none'; object-src 'none'; base-uri 'self'";

    public List<String> getAllowedOrigins() {
        return List.copyOf(allowedOrigins);
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins == null ? new ArrayList<>() : new ArrayList<>(allowedOrigins);
        for (String origin : this.allowedOrigins) {
            validateOrigin(origin);
        }
    }

    public String getContentSecurityPolicy() {
        return contentSecurityPolicy;
    }

    public List<String> getBootstrapAllowedSubjects() {
        return List.copyOf(bootstrapAllowedSubjects);
    }

    public void setBootstrapAllowedSubjects(List<String> values) {
        bootstrapAllowedSubjects =
                values == null ? new ArrayList<>() : new ArrayList<>(values);
    }

    public List<String> getBootstrapAllowedEmails() {
        return List.copyOf(bootstrapAllowedEmails);
    }

    public void setBootstrapAllowedEmails(List<String> values) {
        bootstrapAllowedEmails =
                values == null ? new ArrayList<>() : new ArrayList<>(values);
    }

    public void setContentSecurityPolicy(String contentSecurityPolicy) {
        if (contentSecurityPolicy == null || contentSecurityPolicy.isBlank()) {
            throw new IllegalArgumentException("content security policy must not be blank");
        }
        this.contentSecurityPolicy = contentSecurityPolicy;
    }

    private static void validateOrigin(String origin) {
        if (origin == null || origin.isBlank() || origin.contains("*")) {
            throw new IllegalArgumentException("CORS origins must be explicit");
        }
        URI parsed = URI.create(origin);
        boolean localHttp = "http".equalsIgnoreCase(parsed.getScheme())
                && ("localhost".equalsIgnoreCase(parsed.getHost())
                || "127.0.0.1".equals(parsed.getHost()));
        if (!"https".equalsIgnoreCase(parsed.getScheme()) && !localHttp) {
            throw new IllegalArgumentException("CORS origins must use HTTPS except localhost");
        }
        if (parsed.getHost() == null || parsed.getUserInfo() != null
                || parsed.getPath() != null && !parsed.getPath().isEmpty()
                || parsed.getQuery() != null || parsed.getFragment() != null) {
            throw new IllegalArgumentException("CORS origin must contain only scheme, host and port");
        }
    }
}
