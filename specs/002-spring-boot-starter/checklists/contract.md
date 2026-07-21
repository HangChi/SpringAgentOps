# Contract Ready Checklist

- Feature：`002-spring-boot-starter`
- Gate 状态：Passed（2026-07-21）

- [x] 配置 key、类型、默认值、范围和失败 code 已定义。
- [x] 公共扩展接口和非公共 API 边界已定义。
- [x] Spring AI Observation → 001 映射白名单已定义。
- [x] 版本、兼容与 retry/idempotency 语义明确。
- [x] `configuration.schema.json` 通过 Draft 2020-12 metaschema 与安全默认值校验；生成 metadata 将在 Merge Ready 对比。
- [x] `public-api.json` 签名 snapshot 通过接口集合与 Spring AI 类型隔离校验。
- [x] 001 Schema Version 与 Observation consumer mapping 自动校验通过。
- [x] Spring AI 1.1.x 最低/最新兼容矩阵 manifest 自动校验通过；运行时矩阵保留给 T090/Merge Ready。
- [x] 维护者批准 Contract Ready。

验证入口：`python tools/contract-validation/validate_contracts.py`。2026-07-21 本地结果：Starter contracts PASS，12 个 JSON/YAML 和 87 个 Markdown links PASS。
