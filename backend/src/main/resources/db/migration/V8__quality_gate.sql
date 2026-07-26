CREATE TABLE quality_gate (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    gate_name VARCHAR(256) NOT NULL,
    active_version BIGINT NOT NULL,
    latest_version BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_quality_gate_name UNIQUE (project_id, gate_name),
    INDEX idx_quality_gate_project (project_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE quality_gate_version (
    internal_id BINARY(16) NOT NULL,
    gate_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version_number BIGINT NOT NULL,
    gate_name VARCHAR(256) NOT NULL,
    enabled BOOLEAN NOT NULL,
    rules_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_quality_gate_version UNIQUE (gate_id, version_number),
    CONSTRAINT fk_quality_gate_version_gate FOREIGN KEY (gate_id) REFERENCES quality_gate (internal_id),
    INDEX idx_quality_gate_version_project (project_id, gate_id, version_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE quality_gate_evaluation (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    gate_id BINARY(16) NOT NULL,
    gate_version_id BINARY(16) NOT NULL,
    gate_version BIGINT NOT NULL,
    comparison_id BINARY(16) NOT NULL,
    comparison_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status_name VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    rule_results_json JSON NOT NULL,
    result_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    evaluated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_quality_gate_evaluation UNIQUE (gate_version_id, comparison_id),
    CONSTRAINT fk_quality_gate_evaluation_gate FOREIGN KEY (gate_id) REFERENCES quality_gate (internal_id),
    CONSTRAINT fk_quality_gate_evaluation_version FOREIGN KEY (gate_version_id)
        REFERENCES quality_gate_version (internal_id),
    CONSTRAINT fk_quality_gate_evaluation_comparison FOREIGN KEY (comparison_id)
        REFERENCES evaluation_comparison (internal_id),
    INDEX idx_quality_gate_evaluation_project (project_id, evaluated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
