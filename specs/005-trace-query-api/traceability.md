# Trace Query API 追踪矩阵

| Requirements | Tasks/tests |
|---|---|
| FR-TQ-001/002/009 | `MysqlTraceQueryRepositoryIntegrationTest`: default window、combined filters、stable cursor、filter binding；`CursorCodecTest` |
| FR-TQ-003 | `httpListPaginatesWithoutReturningSpanOrContentPayloads`；V3 Trace projections |
| FR-TQ-004/006 | `detailReturnsDeterministicFlatSpansAndMarksMissingParentAsOrphan`、`parentCycleIsDiagnosedWithoutRecursiveFailure` |
| FR-TQ-005 | Content descriptor/HTTP state、empty、pending、no-store 测试；`LocalFileContentStoreTest` read path |
| FR-TQ-007/008、NFR-SEC | unauthorized/missing 统一 404、跨 Project repository isolation、`TraceQueryControllerFailureTest` |
| NFR-PERF | `queryCountsIndexPlanAndLocalP95BudgetsStayBounded`: list=1 SQL、detail=3 SQL、EXPLAIN、1000 Trace P95 |
| NFR-TEST | MySQL 8.4 Testcontainers、`TraceQueryOpenApiContractTest`、`TraceQueryGeneratedClientSmokeTest`、`TraceQueryArchitectureTest` |
