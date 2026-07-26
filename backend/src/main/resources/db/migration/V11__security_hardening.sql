CREATE TABLE security_organization (
    organization_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (organization_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO security_organization (organization_id, display_name, created_at)
VALUES ('default', 'Default Organization', UTC_TIMESTAMP(6));

CREATE TABLE security_user_identity (
    internal_id BINARY(16) NOT NULL,
    issuer VARCHAR(512) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    subject_value VARCHAR(512) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    email_address VARCHAR(320) NULL,
    active BOOLEAN NOT NULL,
    created_at DATETIME(6) NOT NULL,
    last_login_at DATETIME(6) NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_security_identity UNIQUE (issuer, subject_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_project (
    internal_id BINARY(16) NOT NULL,
    organization_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    project_name VARCHAR(255) NOT NULL,
    state_name VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version_number BIGINT NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT fk_security_project_organization FOREIGN KEY (organization_id)
        REFERENCES security_organization (organization_id),
    CONSTRAINT uk_security_project_name UNIQUE (organization_id, project_name),
    CONSTRAINT chk_security_project_state CHECK (state_name IN ('ACTIVE', 'ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_project_membership (
    project_id BINARY(16) NOT NULL,
    user_id VARCHAR(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    role_name VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (project_id, user_id),
    CONSTRAINT fk_security_membership_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id),
    CONSTRAINT chk_security_membership_role CHECK
        (role_name IN ('OWNER', 'MAINTAINER', 'DEVELOPER', 'VIEWER')),
    INDEX idx_security_membership_user (user_id, project_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_project_environment (
    internal_id BINARY(16) NOT NULL,
    project_id BINARY(16) NOT NULL,
    environment_name VARCHAR(128) NOT NULL,
    archived BOOLEAN NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT fk_security_environment_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id),
    CONSTRAINT uk_security_environment_name UNIQUE (project_id, environment_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_api_key (
    internal_id BINARY(16) NOT NULL,
    project_id BINARY(16) NOT NULL,
    label_value VARCHAR(128) NOT NULL,
    prefix_value CHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    salt_value CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    hash_value CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    pepper_reference VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NULL,
    revoke_after DATETIME(6) NULL,
    revoked_at DATETIME(6) NULL,
    last_used_at DATETIME(6) NULL,
    version_number BIGINT NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT fk_security_api_key_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id),
    CONSTRAINT uk_security_api_key_prefix UNIQUE (prefix_value),
    INDEX idx_security_api_key_project (project_id, revoked_at, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_capture_policy_version (
    internal_id BINARY(16) NOT NULL,
    project_id BINARY(16) NOT NULL,
    version_number BIGINT NOT NULL,
    capture_enabled BOOLEAN NOT NULL,
    fixed_keys_json JSON NOT NULL,
    regexes_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    created_by VARCHAR(512) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT fk_security_capture_policy_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id),
    CONSTRAINT uk_security_capture_policy_version UNIQUE (project_id, version_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_audit_record (
    internal_id BINARY(16) NOT NULL,
    actor_id VARCHAR(512) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    project_id BINARY(16) NULL,
    action_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    target_value VARCHAR(512) NOT NULL,
    summary_digest CHAR(71) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (internal_id),
    INDEX idx_security_audit_project_time (project_id, occurred_at, internal_id),
    CONSTRAINT chk_security_audit_digest CHECK
        (summary_digest REGEXP '^sha256:[0-9a-f]{64}$')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_retention_policy (
    project_id BINARY(16) NOT NULL,
    trace_days INT NOT NULL,
    content_days INT NOT NULL,
    github_delivery_days INT NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    updated_by VARCHAR(512) NOT NULL,
    version_number BIGINT NOT NULL,
    PRIMARY KEY (project_id),
    CONSTRAINT fk_security_retention_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id),
    CONSTRAINT chk_security_retention_days CHECK
        (trace_days >= 1 AND content_days >= 1 AND github_delivery_days >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_retention_run (
    internal_id BINARY(16) NOT NULL,
    project_id BINARY(16) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    completed_at DATETIME(6) NULL,
    status_name VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    selected_count BIGINT NOT NULL,
    deleted_count BIGINT NOT NULL,
    retry_count BIGINT NOT NULL,
    result_digest CHAR(71) CHARACTER SET ascii COLLATE ascii_bin NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT fk_security_retention_run_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id),
    INDEX idx_security_retention_run_project_time (project_id, started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_accepted_risk (
    risk_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    owner_value VARCHAR(255) NOT NULL,
    impact_summary VARCHAR(2048) NOT NULL,
    compensating_controls VARCHAR(4096) NOT NULL,
    evidence_reference VARCHAR(1024) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (risk_id),
    INDEX idx_security_accepted_risk_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
