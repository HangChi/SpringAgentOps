ALTER TABLE evaluation_suite
    ADD COLUMN evaluator_definitions_json JSON NOT NULL DEFAULT (JSON_ARRAY()) AFTER evaluator_refs_json;

ALTER TABLE evaluation_run
    ADD COLUMN evaluator_definitions_json JSON NOT NULL DEFAULT (JSON_ARRAY()) AFTER evaluator_refs_json;
