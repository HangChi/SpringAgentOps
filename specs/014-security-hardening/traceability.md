# Security Hardening 追踪矩阵

| Requirements | Implementation | Verification |
|---|---|---|
| FR-SH-001/002 | `SecurityConfiguration`, `OidcBootstrapPolicy`, `BootstrapTokenService`, V11 identity/organization tables | `BrowserSecurityBaselineTest`, `OidcBootstrapPolicyTest`, `BootstrapTokenServiceTest` |
| FR-SH-003 | `ProjectAuthorizationPolicy`, `ProjectAccessDecisions`, resource authorizer adapters | `ProjectAuthorizationPolicyTest`, `CrossProjectAuthorizationTest` |
| FR-SH-004 | `ProjectManagement`, `JdbcProjectRepository`, V11 project/environment tables | `ProjectManagementTest`, `MysqlSecurityPersistenceIntegrationTest` |
| FR-SH-005 | `ApiKeyService`, `JdbcApiKeyRepository`, external pepper port | `ApiKeyServiceTest`, `MysqlSecurityPersistenceIntegrationTest` |
| FR-SH-006 | `CapturePolicyService`, `JdbcCapturePolicyRepository`, RE2/J rules | `CapturePolicyServiceTest`, ingestion redaction tests |
| FR-SH-007 | append-only `AuditPort`, `JdbcSecurityAuditPort`, digest-only summaries | `AuditSummaryTest`, `MysqlSecurityPersistenceIntegrationTest` |
| FR-SH-008 | show-once/redacted secret value objects and pre-write redaction | API key, ingestion, GitHub token, evaluator and frontend storage canary tests |
| FR-SH-009 | strict CORS, CSRF, CSP/headers, secure cookie defaults, no forwarded-header trust | `BrowserSecurityBaselineTest`, frontend E2E |
| FR-SH-010 | `RetentionCoordinator` and bounded trace/content/GitHub delivery cleaners | `RetentionCoordinatorTest`, `MysqlTraceStorageIntegrationTest` |
| FR-SH-011 | `.github/workflows/security.yml`, Dependabot and policy validator | `tools/security/test_verify_security_baseline.py`, baseline validator |
| FR-SH-012 / NFR-SH-SEC-001 | default deny, negative Project cases and TM evidence ledger | `threat-evidence.md`, cross-project/security suites |
| NFR-SH-TEST-001 | longitudinal unit, integration, architecture, E2E and policy tests | Maven, pnpm and Python verification commands in quickstart |
