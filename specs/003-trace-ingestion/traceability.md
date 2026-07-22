# Trace Ingestion 追踪矩阵

| Requirements | Contract/design | Tasks | Automated tests |
|---|---|---|---|
| FR-ING-001/004/008/009 | 001 OpenAPI/Schema | T020–040、T110 | provider contract / partial success |
| FR-ING-002/011 | auth/rate ports | T010、T090 | project authentication / quota |
| FR-ING-003 | plan size guard | T080 | gzip bomb / depth limits |
| FR-ING-005/012 | redaction boundary | T070、T090 | secret canary |
| FR-ING-006/007 | idempotency ports | T050–060 | replay/conflict/concurrency |
| FR-ING-010 | contracts ports | T100 | Modulith/ArchUnit |
| NFR-ING-* | plan security/TDD | T080–110 | fault, load, contract suite |

所有 8 个验收场景均映射到至少一个已完成任务，并由 `AuthenticationIngestionHttpTest`、`TraceIngestionHttpTest`、`TraceIngestionProviderContractTest` 或 `IngestionModularityTest` 自动验证。
