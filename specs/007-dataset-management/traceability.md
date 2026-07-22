# Dataset Management 追踪矩阵

| Requirements | Tasks/tests |
|---|---|
| FR-DS-001/002/003/007 | T010–020、T060；`MysqlDatasetManagementIntegrationTest` CRUD/version/immutability/reference tests |
| FR-DS-004/005/009 | T030–040、T080；`DatasetJsonlCodecTest` limits/bounded report/load 与 MySQL zero-commit/idempotency tests |
| FR-DS-006 | T050；stable export 与 semantic round-trip tests |
| FR-DS-008、NFR-SEC | T070；audit canary、cross-project HTTP、`DatasetArchitectureTest` 默认拒绝与端口边界 |
| NFR-TEST | T010–080；18 项 Dataset tests、MySQL 8.4 Testcontainers、OpenAPI Generator 和 generated-client smoke |
