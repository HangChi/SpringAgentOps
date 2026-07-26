CREATE TABLE pr_check_configuration (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    repository_node_id VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    suite_id BINARY(16) NOT NULL,
    suite_name VARCHAR(255) NOT NULL,
    base_branch VARCHAR(255) NOT NULL,
    include_paths_json JSON NOT NULL,
    exclude_paths_json JSON NOT NULL,
    baseline_channel VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    gate_id BINARY(16) NOT NULL,
    gate_version BIGINT NOT NULL,
    enabled BOOLEAN NOT NULL,
    version_number BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_pr_check_configuration_repository UNIQUE (repository_node_id),
    INDEX idx_pr_check_configuration_project (project_id, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE pr_check_execution (
    internal_id BINARY(16) NOT NULL,
    configuration_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    repository_node_id VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    repository_full_name VARCHAR(512) NOT NULL,
    pull_request_number BIGINT NOT NULL,
    head_sha VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    suite_id BINARY(16) NOT NULL,
    suite_name VARCHAR(255) NOT NULL,
    baseline_channel VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    config_version BIGINT NOT NULL,
    gate_id BINARY(16) NOT NULL,
    gate_version BIGINT NOT NULL,
    attempt_number INT NOT NULL,
    status_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    check_run_id BIGINT NULL,
    evaluation_run_id BINARY(16) NULL,
    conclusion_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NULL,
    last_published_state VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    lease_until DATETIME(6) NULL,
    next_attempt_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_pr_check_execution_attempt UNIQUE
        (repository_node_id, pull_request_number, head_sha, suite_id,
         config_version, attempt_number),
    CONSTRAINT fk_pr_check_execution_configuration FOREIGN KEY (configuration_id)
        REFERENCES pr_check_configuration (internal_id),
    INDEX idx_pr_check_execution_active
        (repository_node_id, pull_request_number, status_name, updated_at),
    INDEX idx_pr_check_execution_recovery
        (status_name, next_attempt_at, lease_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE pr_check_delivery (
    delivery_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    execution_id BINARY(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (delivery_id),
    CONSTRAINT fk_pr_check_delivery_execution FOREIGN KEY (execution_id)
        REFERENCES pr_check_execution (internal_id),
    INDEX idx_pr_check_delivery_execution (execution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
