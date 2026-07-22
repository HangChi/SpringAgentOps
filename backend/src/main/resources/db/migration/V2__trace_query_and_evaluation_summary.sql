CREATE INDEX idx_trace_project_started
    ON trace_record (project_id, started_at DESC, external_trace_id);

CREATE INDEX idx_span_project_started
    ON span_record (project_id, started_at DESC, external_trace_id, external_span_id);

CREATE TABLE evaluation_result_summary (
    internal_id BINARY(16) NOT NULL,
    project_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    external_trace_id BINARY(16) NOT NULL,
    evaluator_id VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
    summary_json JSON NOT NULL,
    evaluated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (internal_id),
    INDEX idx_evaluation_project_trace (project_id, external_trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
