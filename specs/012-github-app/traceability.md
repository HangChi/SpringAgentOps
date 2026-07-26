# GitHub App Foundation 追踪矩阵

| Requirements | Tasks/tests |
|---|---|
| FR-GA-001/010 | `MysqlGitHubAppIntegrationTest` installation/repository removal/suspension |
| FR-GA-002 | `MysqlGitHubAppIntegrationTest` binding uniqueness/audit/project isolation |
| FR-GA-003 | `GitHubWebhookVerifierTest` official vector、rotation、forgery |
| FR-GA-004/006、NFR-REL | `MysqlGitHubAppIntegrationTest` concurrent duplicate、inbox/outbox、retry/retention |
| FR-GA-005 | `GitHubWebhookReceiverTest` body/content/event/action boundary；`GitHubWebhookControllerTest` |
| FR-GA-007/008、NFR-SEC | `RsaGitHubAppJwtProviderTest`、`GitHubInstallationTokenProviderTest`、WireMock API stub |
| FR-GA-009 | `GitHubAppContractTest` exact permission/event manifest |
| NFR-TEST | Testcontainers MySQL、WireMock、官方形状 fixtures、OpenAPI generator 与 JSON Schema |
