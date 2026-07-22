# Trace Storage 追踪矩阵

| Requirements | Tasks | Verification evidence |
|---|---|---|
| FR-TS-001/002 | T010–030 | `firstWritePersistsAndSameCanonicalSpansAreDuplicates`、`fiftyConcurrentIdenticalWritesProduceOneAcceptedSpan`、`changedCanonicalSpanIsConflictAndFirstValueRemainsImmutable` |
| FR-TS-003 | T040 | `childBeforeParentAndLateSpanAreAcceptedWhileCompletionIsMonotonic` |
| FR-TS-004/005 | T050 | `LocalFileContentStoreTest`、数据库回滚补偿与 finalize Outbox 故障注入 |
| FR-TS-006 | T070 | `requestReservationReplaysCompletedResponseConflictsAndRecoversExpiredLease`、24 小时下限测试 |
| FR-TS-007 | T080 | MySQL 8.4 上 Flyway V1→V2、`projectTimeQueryAdvertisesTheCompositeIndex`、批次上限测试 |
| FR-TS-008/009 | T090 | `retentionIsBoundedRetriesObjectFailureAndPreservesEvaluationSummary` |
| FR-TS-010/NFR-SEC | T060 | `TraceStorageArchitectureTest`、`identicalExternalIdsRemainIsolatedByProject` |
| NFR-REL/TEST | T020、T050、T100 | 50 路并发、事务/对象故障注入、MySQL Testcontainers 11 场景 |

验证类：`backend/src/test/java/io/springagentops/trace/MysqlTraceStorageIntegrationTest.java`。
