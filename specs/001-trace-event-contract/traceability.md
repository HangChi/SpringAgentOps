# Trace Event Contract 追踪矩阵

- Feature ID：`001-trace-event-contract`
- 状态：Accepted
- 更新日期：2026-07-21

## 1. 平台需求映射

| 平台需求 | Feature 需求 | 说明 |
|---|---|---|
| FR-TRACE-001 | FR-TEC-001、013 | 批量接收与结果语义 |
| FR-TRACE-002 | FR-TEC-004、005 | Trace/Resource 必填字段 |
| FR-TRACE-003 | FR-TEC-006 | Span 必填字段 |
| FR-TRACE-004 | FR-TEC-006 | 六类 Span Type |
| FR-TRACE-005 | FR-TEC-007 | 跨服务相同 Trace ID |
| FR-TRACE-006 | FR-TEC-011、012 | Span 与请求级幂等 |
| FR-TRACE-007 | FR-TEC-013 | 部分成功 |
| FR-TRACE-008 | FR-TEC-014 | Batch/request 限制 |
| FR-TRACE-009 | FR-TEC-014 | GZIP |
| FR-TRACE-010 | FR-TEC-002 | Schema Version |
| FR-CONSOLE-007 | FR-TEC-009 | 区分 NOT_CAPTURED 与空内容 |
| FR-CONSOLE-008 | FR-TEC-009、014 | 大内容显式建模和限额 |
| FR-SECURITY-001/002 | FR-TEC-009 | 默认不采集、显式开启 |
| FR-SECURITY-003–006 | FR-TEC-010 | 持久化前不可逆脱敏边界 |
| NFR-PERF-001/002 | FR-TEC-014 | 为 Starter 异步/GZIP 批量提供契约 |
| NFR-REL-001 | FR-TEC-011、012、NFR-TEC-REL-001 | 幂等 |
| NFR-SEC-001/002/004/006 | FR-TEC-010、012、015、NFR-TEC-SEC-001/002 | 鉴权、隔离、秘密保护 |
| NFR-MAINTAIN-003 | FR-TEC-001 | OpenAPI 契约 |
| NFR-TEST-001 | NFR-TEC-TEST-001 | 需求测试追踪 |

## 2. Feature 追踪矩阵

| Requirement | Contract / Design | Tasks | Planned verification |
|---|---|---|---|
| FR-TEC-001 | OpenAPI path；`TraceBatch` | T020、T040、T050 | `IngestionOpenApiValidationTest` |
| FR-TEC-002 | `schemaVersion const 1.0.0`；400 response | T020、T052 | `UnsupportedSchemaVersionContractTest` |
| FR-TEC-003 | `$defs.TraceId/SpanId` | T011、T022 | `TraceIdentifierSchemaTest` |
| FR-TEC-004 | `$defs.Resource`；OTel mapping §2 | T020、T060 | `ResourceSchemaTest` |
| FR-TEC-005 | `$defs.TraceEnvelope`；semantic rules | T021、T030 | `TraceEnvelopeSemanticValidatorTest` |
| FR-TEC-006 | `$defs.Span` conditionals | T012、T022 | `SpanTypeConditionalSchemaTest` |
| FR-TEC-007 | clarification Q-005–008；plan §6 | T031、T034 | `CrossServiceOutOfOrderContractTest` |
| FR-TEC-008 | `opentelemetry-mapping.md` | T060、T061 | `OpenTelemetryMappingCompatibilityTest` |
| FR-TEC-009 | `$defs.Content` | T013、T023 | `ContentStateSchemaTest` |
| FR-TEC-010 | plan §9；mapping §7 | T062、T063 | `RedactionBeforePersistenceContractTest` |
| FR-TEC-011 | clarification Q-010；plan §7 | T033、T034 | `SpanIdempotencyContractTest` |
| FR-TEC-012 | Idempotency-Key；409 response | T032、T041、T050、T052 | `RequestIdempotencyContractTest` |
| FR-TEC-013 | 202/207；response schemas | T042、T051 | `PartialSuccessContractTest` |
| FR-TEC-014 | OpenAPI header/413；Schema limits | T024、T041、T050、T052 | `GzipAndLimitContractTest` |
| FR-TEC-015 | `ItemError`/`ErrorResponse` | T042、T051、T052 | `SafeErrorResponseContractTest` |
| FR-TEC-016 | `additionalProperties: false`；Attributes | T015、T022 | `ExtensionBoundarySchemaTest` |
| FR-TEC-017 | `$defs.EstimatedCost` | T014、T021 | `EstimatedCostSchemaTest` |
| FR-TEC-018 | `contracts/examples/*` | T043、T053 | `ContractExampleValidationTest` |
| NFR-TEC-COMPAT-001 | plan §10 | T003、T040 | `ContractCompatibilityPolicyReview` |
| NFR-TEC-PERF-001 | spec §8；plan §3 | T030、T042 | `CompressedPayloadGuardContractTest` |
| NFR-TEC-REL-001 | clarification Q-009；OpenAPI header docs | T032、T041 | `IdempotencyRetentionContractTest` |
| NFR-TEC-SEC-001 | `projectApiKey` security scheme | T041、T050、T063 | `ProjectScopeAuthenticationContractTest` |
| NFR-TEC-SEC-002 | Content/Error/Attributes rules | T013、T015、T062、T063 | `UntrustedTelemetryBoundaryTest` |
| NFR-TEC-TEST-001 | contracts README；tasks B1/B4 | T010–T015、T040–T043、T073 | CI contract validation |

## 3. 验收场景映射

| Acceptance | Requirements | Verification |
|---|---|---|
| AC-TEC-001 | FR-TEC-001、003–006、008、012 | valid fixture + 202 response test |
| AC-TEC-002 | FR-TEC-007 | cross-service/out-of-order integration contract test |
| AC-TEC-003 | FR-TEC-011、012 | exact replay test |
| AC-TEC-004 | FR-TEC-012、015 | 409 example/schema + behavior test |
| AC-TEC-005 | FR-TEC-013、015 | 207 example/schema + partial commit test |
| AC-TEC-006 | FR-TEC-009 | NOT_CAPTURED schema/storage boundary test |
| AC-TEC-007 | FR-TEC-010、NFR-TEC-SEC-002 | secret canary test |
| AC-TEC-008 | FR-TEC-002 | unsupported version test |

## 4. 覆盖结论

- Feature 功能需求：18/18 已映射到 Contract、Task 和 Planned Verification。
- Feature 非功能/安全需求：6/6 已映射。
- 平台 Trace/Security 相关需求均有 Feature 入口。
- 2026-07-21 自动化校验已通过：1 个正向扩展用例、16 个 Schema 负例、9 个语义负例、OpenAPI 3.1.1 外部引用、响应示例、CI 工作流、8 个 JSON/YAML 文件和本地 Markdown 链接均为 PASS。
- 当前验证入口为 [`tools/contract-validation/validate_contracts.py`](../../tools/contract-validation/validate_contracts.py)，CI 入口为 [`.github/workflows/contracts.yml`](../../.github/workflows/contracts.yml)。
