# Spring Boot Starter 追踪矩阵

- Feature ID：`002-spring-boot-starter`
- 状态：Accepted / Merge Ready
- 更新日期：2026-07-22

| Requirement | Contract / design | Tasks | Planned test / evidence |
|---|---|---|---|
| FR-ST-001 | public-api；plan §2 | T001–003 | `CoreHasNoSpringAiDependencyTest` |
| FR-ST-002 | configuration `enabled` | T010–012 | `DisabledStarterHasZeroSideEffectsTest` |
| FR-ST-003 | configuration | T011、T082 | `StarterPropertiesValidationTest`、`ConfigurationMetadataTest` |
| FR-ST-004 | observation-mapping | T020–022 | `CompletedChatModelExportsModelSpanTest` |
| FR-ST-005 | observation-mapping | T030–032 | `FailedToolPreservesBusinessExceptionTest` |
| FR-ST-006 | mapping；data model | T070–072 | `ConcurrentTraceContextIsolationTest`、`SecureTelemetryIdGeneratorTest`、`TraceBatchAssemblerContractTest` |
| FR-ST-007 | 001 schema | T003、T020 | `TracePayloadSchemaCompatibilityTest` |
| FR-ST-008/009 | data model §4 | T050–052 | `BoundedQueueDropPolicyTest` |
| FR-ST-010/011 | plan §8 | T060–063 | `TraceBatchAssemblerContractTest`、`BatchRetryKeepsBytesAndKeyTest`、`BatchTerminalResponseTest` |
| FR-ST-012 | mapping；plan §9 | T040–043 | `ContentRedactedBeforeQueueTest` |
| FR-ST-013 | data model §8 | T080 | `ShutdownTimeoutIsBoundedTest` |
| FR-ST-014 | public-api | T081 | `CustomBeansBackOffDefaultsTest`、`CompleteAutoConfigurationTest` |
| FR-ST-015 | configuration；diagnostics | T011、T052、T082 | `SecretFreeDiagnosticsTest` |
| SEC-ST-001–005 | security sections | T040–043、T052、T082 | `HttpTraceTransportSecurityTest`、`StarterPropertiesValidationTest`、`SecretFreeDiagnosticsTest` |
| NFR-ST-PERF-001 | plan §3、§13 | T091 | `SynchronousPathPerformanceAcceptanceIT`（P95/P99 + blocking probe） |
| NFR-ST-REL-001/002 | plan §10 | T030–032、T062 | fault isolation / retry tests |
| NFR-ST-COMPAT-001 | clarification Q-010；compatibility matrix | T090 | `SpringAiCompatibilityAcceptanceIT`（1.1.0、1.1.7） |
| NFR-ST-TEST-001 | tasks vertical slices | all | ordinary suite + 6 acceptance ITs + contract validation |
| AC-ST-002–005 | Quick Start §5 | T092 | `QuickStartHttpStubAcceptanceIT`（MODEL、TOOL failure、NOT_CAPTURED） |

## 验收覆盖

AC-ST-001–012 均已映射到至少一个任务和公开行为测试；T060–T063、T070–T072、T080–T082、T090–T093 均已完成可复现验证。2026-07-22 最终执行 `-Pstarter-acceptance verify`：普通测试 121 个、验收 IT 6 个和 Spring AI 1.1.0/1.1.7 两格兼容矩阵全部通过；同步增量开销 P95=16 µs、P99=46 µs；机器契约校验同时通过 13 个 JSON/YAML 与 87 个 Markdown 链接。Feature 达到 Merge Ready。
