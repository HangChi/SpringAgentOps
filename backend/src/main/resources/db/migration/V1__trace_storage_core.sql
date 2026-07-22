CREATE TABLE trace_record (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    external_trace_id BINARY(16) NOT NULL,
    root_span_id BINARY(8) NULL,
    completion VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    started_at DATETIME(6) NOT NULL,
    ended_at DATETIME(6) NULL,
    source_json JSON NOT NULL,
    resource_json JSON NOT NULL,
    trace_metadata_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_trace_project_external UNIQUE (project_id, external_trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE span_record (
    internal_id BINARY(16) NOT NULL,
    trace_internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    external_trace_id BINARY(16) NOT NULL,
    external_span_id BINARY(8) NOT NULL,
    parent_span_id BINARY(8) NULL,
    canonical_digest BINARY(32) NOT NULL,
    digest_algorithm VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    span_type VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    started_at DATETIME(6) NOT NULL,
    ended_at DATETIME(6) NULL,
    span_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_span_project_trace_span
        UNIQUE (project_id, external_trace_id, external_span_id),
    CONSTRAINT fk_span_trace FOREIGN KEY (trace_internal_id)
        REFERENCES trace_record (internal_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE content_reference (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    external_trace_id BINARY(16) NOT NULL,
    external_span_id BINARY(8) NOT NULL,
    content_kind VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    media_type VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    opaque_reference VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    staging_token VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    staged_at DATETIME(6) NOT NULL,
    available_at DATETIME(6) NULL,
    delete_attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NULL,
    last_error_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_content_opaque UNIQUE (opaque_reference),
    INDEX idx_content_project_trace (project_id, external_trace_id),
    INDEX idx_content_status_retry (status, next_attempt_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE request_idempotency (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    idempotency_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    payload_digest BINARY(32) NOT NULL,
    status VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reservation_token BINARY(16) NOT NULL,
    lease_until DATETIME(6) NOT NULL,
    response_status INT NULL,
    response_content_type VARCHAR(255) NULL,
    response_request_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    response_body MEDIUMBLOB NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    CONSTRAINT uk_idempotency_project_key UNIQUE (project_id, idempotency_key),
    CONSTRAINT uk_idempotency_reservation UNIQUE (reservation_token),
    INDEX idx_idempotency_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE storage_outbox (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_type VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    aggregate_reference VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    payload_json JSON NOT NULL,
    status VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NOT NULL,
    lease_until DATETIME(6) NULL,
    last_error_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    completed_at DATETIME(6) NULL,
    PRIMARY KEY (internal_id),
    INDEX idx_outbox_claim (status, next_attempt_at, lease_until),
    INDEX idx_outbox_project (project_id, aggregate_reference)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE retention_job (
    internal_id BINARY(16) NOT NULL,
    job_type VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    cursor_value VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NULL,
    status VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NOT NULL,
    lease_until DATETIME(6) NULL,
    last_error_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    INDEX idx_retention_claim (status, next_attempt_at, lease_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
