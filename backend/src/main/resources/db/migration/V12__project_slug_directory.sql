CREATE TABLE security_project_slug (
    project_slug VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    project_id BINARY(16) NOT NULL,
    PRIMARY KEY (project_slug),
    CONSTRAINT uk_security_project_slug_project UNIQUE (project_id),
    CONSTRAINT fk_security_project_slug_project FOREIGN KEY (project_id)
        REFERENCES security_project (internal_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
