package io.springagentops.security;

/** Server-side permissions; any action absent from this enum is denied. */
public enum ProjectPermission {
    PROJECT_READ,
    PROJECT_UPDATE,
    PROJECT_ARCHIVE,
    MEMBERSHIP_MANAGE,
    API_KEY_MANAGE,
    INTEGRATION_MANAGE,
    ENVIRONMENT_READ,
    ENVIRONMENT_MANAGE,
    POLICY_READ,
    POLICY_MANAGE,
    DATA_READ,
    DATA_MANAGE,
    RUN_READ,
    RUN_EXECUTE,
    AUDIT_READ,
    RETENTION_MANAGE
}
