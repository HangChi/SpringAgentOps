ALTER TABLE evaluation_case_execution
    ADD COLUMN cost_currency VARCHAR(3) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER cost_micros,
    ADD COLUMN tool_error_count BIGINT NULL AFTER cost_currency;

CREATE TABLE evaluation_baseline (
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    suite_id BINARY(16) NOT NULL,
    channel_name VARCHAR(63) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    run_id BINARY(16) NOT NULL,
    version_number BIGINT NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (project_id, suite_id, channel_name),
    CONSTRAINT fk_evaluation_baseline_suite FOREIGN KEY (suite_id) REFERENCES evaluation_suite (internal_id),
    CONSTRAINT fk_evaluation_baseline_run FOREIGN KEY (run_id) REFERENCES evaluation_run (internal_id),
    INDEX idx_evaluation_baseline_run (run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE evaluation_comparison (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    suite_id BINARY(16) NOT NULL,
    channel_name VARCHAR(63) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    baseline_run_id BINARY(16) NOT NULL,
    candidate_run_id BINARY(16) NOT NULL,
    dataset_version_id BINARY(16) NOT NULL,
    algorithm_version VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_json JSON NOT NULL,
    result_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    idempotency_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_evaluation_comparison_idempotency UNIQUE (project_id, idempotency_key),
    CONSTRAINT fk_evaluation_comparison_suite FOREIGN KEY (suite_id) REFERENCES evaluation_suite (internal_id),
    CONSTRAINT fk_evaluation_comparison_baseline FOREIGN KEY (baseline_run_id) REFERENCES evaluation_run (internal_id),
    CONSTRAINT fk_evaluation_comparison_candidate FOREIGN KEY (candidate_run_id) REFERENCES evaluation_run (internal_id),
    INDEX idx_evaluation_comparison_project (project_id, created_at),
    INDEX idx_evaluation_comparison_runs (baseline_run_id, candidate_run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
