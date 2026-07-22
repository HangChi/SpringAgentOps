CREATE TABLE dataset_record (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    dataset_name VARCHAR(256) NOT NULL,
    description_text VARCHAR(4000) NULL,
    status_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    next_version_number INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    INDEX idx_dataset_project_status (project_id, status_name, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE dataset_version (
    internal_id BINARY(16) NOT NULL,
    dataset_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version_number INT NOT NULL,
    state_name VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    case_count INT NOT NULL,
    import_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    content_digest BINARY(32) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    published_at DATETIME(6) NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_dataset_version_number UNIQUE (dataset_id, version_number),
    CONSTRAINT uk_dataset_import_key UNIQUE (dataset_id, import_key),
    CONSTRAINT fk_dataset_version_dataset FOREIGN KEY (dataset_id)
        REFERENCES dataset_record (internal_id),
    INDEX idx_dataset_version_project (project_id, dataset_id, version_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE dataset_test_case (
    internal_id BINARY(16) NOT NULL,
    version_id BINARY(16) NOT NULL,
    case_id VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    ordinal_number INT NOT NULL,
    case_name VARCHAR(256) NOT NULL,
    input_json JSON NOT NULL,
    expected_output_json JSON NULL,
    expected_output_present BOOLEAN NOT NULL,
    metadata_json JSON NOT NULL,
    tags_json JSON NOT NULL,
    enabled_flag BOOLEAN NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_dataset_case_id UNIQUE (version_id, case_id),
    CONSTRAINT fk_dataset_case_version FOREIGN KEY (version_id)
        REFERENCES dataset_version (internal_id),
    INDEX idx_dataset_case_order (version_id, case_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE dataset_audit_event (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_id VARCHAR(128) NOT NULL,
    action_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    resource_type VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    resource_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    before_summary JSON NOT NULL,
    after_summary JSON NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    INDEX idx_dataset_audit_project_time (project_id, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
