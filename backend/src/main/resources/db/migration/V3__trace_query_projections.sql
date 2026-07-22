ALTER TABLE trace_record
    ADD COLUMN service_name VARCHAR(255) NULL,
    ADD COLUMN environment_name VARCHAR(128) NULL,
    ADD COLUMN agent_name VARCHAR(255) NULL,
    ADD COLUMN status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN duration_ms BIGINT NULL,
    ADD COLUMN token_count BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN estimated_cost DECIMAL(20, 8) NULL,
    ADD COLUMN estimated_cost_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL;

ALTER TABLE span_record
    ADD COLUMN agent_name VARCHAR(255) NULL,
    ADD COLUMN model_name VARCHAR(255) NULL,
    ADD COLUMN tool_name VARCHAR(255) NULL,
    ADD COLUMN input_tokens BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN output_tokens BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN reasoning_tokens BIGINT NOT NULL DEFAULT 0;

UPDATE span_record
SET agent_name = JSON_UNQUOTE(JSON_EXTRACT(span_json, '$.attributes."gen_ai.agent.name"')),
    model_name = COALESCE(
        JSON_UNQUOTE(JSON_EXTRACT(span_json, '$.attributes."gen_ai.request.model"')),
        JSON_UNQUOTE(JSON_EXTRACT(span_json, '$.attributes."gen_ai.response.model"'))),
    tool_name = JSON_UNQUOTE(JSON_EXTRACT(span_json, '$.attributes."gen_ai.tool.name"')),
    input_tokens = COALESCE(JSON_EXTRACT(span_json, '$.attributes."gen_ai.usage.input_tokens"') + 0, 0),
    output_tokens = COALESCE(JSON_EXTRACT(span_json, '$.attributes."gen_ai.usage.output_tokens"') + 0, 0),
    reasoning_tokens = COALESCE(JSON_EXTRACT(
        span_json, '$.attributes."gen_ai.usage.reasoning.output_tokens"') + 0, 0);

UPDATE trace_record trace
SET service_name = JSON_UNQUOTE(JSON_EXTRACT(resource_json, '$.serviceName')),
    environment_name = JSON_UNQUOTE(JSON_EXTRACT(resource_json, '$.environment')),
    status_code = JSON_UNQUOTE(JSON_EXTRACT(trace_metadata_json, '$.status.code')),
    duration_ms = CASE WHEN ended_at IS NULL THEN 0
        ELSE TIMESTAMPDIFF(MICROSECOND, started_at, ended_at) DIV 1000 END,
    estimated_cost = JSON_EXTRACT(trace_metadata_json, '$.estimatedCost.amount') + 0,
    estimated_cost_status = JSON_UNQUOTE(JSON_EXTRACT(trace_metadata_json, '$.estimatedCost.status')),
    agent_name = (SELECT MAX(span.agent_name) FROM span_record span
        WHERE span.trace_internal_id = trace.internal_id),
    token_count = (SELECT COALESCE(SUM(
        span.input_tokens + span.output_tokens + span.reasoning_tokens), 0)
        FROM span_record span WHERE span.trace_internal_id = trace.internal_id);

CREATE INDEX idx_trace_project_status_time
    ON trace_record (project_id, status_code, started_at DESC, external_trace_id);
CREATE INDEX idx_trace_project_service_time
    ON trace_record (project_id, service_name, started_at DESC, external_trace_id);
CREATE INDEX idx_trace_project_environment_time
    ON trace_record (project_id, environment_name, started_at DESC, external_trace_id);
CREATE INDEX idx_trace_project_agent_time
    ON trace_record (project_id, agent_name, started_at DESC, external_trace_id);
CREATE INDEX idx_span_project_model_trace
    ON span_record (project_id, model_name, external_trace_id);
CREATE INDEX idx_span_project_tool_trace
    ON span_record (project_id, tool_name, external_trace_id);
