CREATE TABLE github_installation (
    host_name VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    installation_id BIGINT NOT NULL,
    account_node_id VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NULL,
    account_login VARCHAR(255) NULL,
    state_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    permissions_json JSON NOT NULL,
    repository_selection VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (host_name, installation_id),
    INDEX idx_github_installation_state (state_name, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE github_repository (
    host_name VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    repository_node_id VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    repository_id BIGINT NOT NULL,
    installation_id BIGINT NOT NULL,
    full_name VARCHAR(512) NOT NULL,
    state_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (host_name, repository_node_id),
    CONSTRAINT fk_github_repository_installation FOREIGN KEY (host_name, installation_id)
        REFERENCES github_installation (host_name, installation_id),
    INDEX idx_github_repository_installation (host_name, installation_id, state_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE github_repository_binding (
    internal_id BINARY(16) NOT NULL,
    host_name VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    repository_node_id VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    installation_id BIGINT NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    state_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version_number BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_github_repository_binding UNIQUE (host_name, repository_node_id),
    CONSTRAINT fk_github_binding_repository FOREIGN KEY (host_name, repository_node_id)
        REFERENCES github_repository (host_name, repository_node_id),
    INDEX idx_github_binding_project (project_id, state_name, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE github_webhook_delivery (
    delivery_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    action_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    payload_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    matched_secret_version VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    received_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (delivery_id),
    INDEX idx_github_delivery_expiry (expires_at, status_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE github_webhook_inbox (
    delivery_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    minimal_payload_json JSON NOT NULL,
    status_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attempt_count INT NOT NULL,
    lease_until DATETIME(6) NULL,
    next_attempt_at DATETIME(6) NOT NULL,
    last_error_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (delivery_id),
    CONSTRAINT fk_github_inbox_delivery FOREIGN KEY (delivery_id)
        REFERENCES github_webhook_delivery (delivery_id),
    INDEX idx_github_inbox_work (status_name, next_attempt_at, lease_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE github_outbox (
    internal_id BINARY(16) NOT NULL,
    delivery_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_type VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    payload_json JSON NOT NULL,
    status_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attempt_count INT NOT NULL,
    lease_until DATETIME(6) NULL,
    next_attempt_at DATETIME(6) NOT NULL,
    last_error_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_github_outbox_delivery UNIQUE (delivery_id),
    CONSTRAINT fk_github_outbox_delivery FOREIGN KEY (delivery_id)
        REFERENCES github_webhook_delivery (delivery_id),
    INDEX idx_github_outbox_work (status_name, next_attempt_at, lease_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE github_audit_event (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_id VARCHAR(128) NOT NULL,
    action_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    resource_type VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    resource_id VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    summary_json JSON NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    INDEX idx_github_audit_project_time (project_id, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
