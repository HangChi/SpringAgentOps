# Quality Gate 追踪矩阵

| Requirements | Tasks/tests |
|---|---|
| FR-QG-001/008 | `MysqlQualityGateIntegrationTest#createVersionActivateAndDisableAreImmutableAndAudited` |
| FR-QG-002 | `QualityGateEngineTest#allSixRulesPassAtTheirInclusiveBoundaries`、`reportsEveryFailureWithoutShortCircuiting` |
| FR-QG-003/007 | `QualityGateEngineTest#ruleOrderDoesNotChangeResultsOrDigest`、MySQL replay assertions |
| FR-QG-004/005/006 | missing/coverage、fail-closed、precedence、disabled engine tests |
| FR-QG-009 | MySQL management 与 REST Project scope tests |
| T100 / contracts | `QualityGateContractTest`、`QualityGateGeneratedClientSmokeTest`、event summary assertions |
| NFR-QG-TEST-001 | 8 个 pure engine tests、4 个 MySQL integration tests、4 个 schema/OpenAPI tests、1 个 generated-client test |
