# Spring Boot Starter 追踪矩阵

- Feature ID：`002-spring-boot-starter`
- 状态：Accepted / Implementation Ready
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
| NFR-ST-PERF-001 | plan §3、§13 | T091 | sync path benchmark |
| NFR-ST-REL-001/002 | plan §10 | T030–032、T062 | fault isolation / retry tests |
| NFR-ST-COMPAT-001 | clarification Q-010 | T090 | version matrix |
| NFR-ST-TEST-001 | tasks vertical slices | all | CI suite |

## 验收覆盖

AC-ST-001–012 均已映射到至少一个任务和公开行为测试；T060–T063、T070–T072、T080–T082 已逐个观察 RED/GREEN 或完成特征化回归，其余未完成任务仍为 Planned。配置、公共 API 和 Observation 映射机器契约已于 2026-07-22 验证通过；兼容与性能矩阵保留给 T090–T091。
