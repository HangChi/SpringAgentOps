# Trace Event Contract 任务分解

- Feature ID：`001-trace-event-contract`
- 状态：Completed（Contract Ready）
- 规则：测试/校验任务必须先于依赖它的契约定稿任务

## 任务状态

- `[x]` 已完成并有仓库证据
- `[ ]` 未完成
- `B` 可并行执行的批次

## Phase 0：规格基线

- [x] **T001** 汇总平台 FR-TRACE、FR-SECURITY、NFR-REL/SEC/MAINTAIN/TEST 对本 Feature 的约束。依赖：无。需求：全部。
- [x] **T002** 决定 Feature 边界与非目标，明确不实现 Starter、Controller、存储和 OTLP。依赖：T001。需求：FR-TEC-001、008。
- [x] **T003** 关闭 OQ-001、002、005、006、007、008 的契约级结论并记录理由。依赖：T001。需求：FR-TEC-002、007、008、011–017。
- [x] **T004** 由维护者接受项目宪法、ADR-0002、ADR-0003 或批准替代决策。依赖：T003。证据：ADR-0002、ADR-0003 于 2026-07-21 Accepted。

## Phase 1：Schema 测试先行（B1）

- [x] **T010** 建立 Draft 2020-12 metaschema 与 format assertion 校验。依赖：T003。证据：`validate_contracts.py`、`timestamp-format-is-asserted`。
- [x] **T011** 为 Trace/Span ID、全零值和大小写建立正/负向校验。依赖：T010。证据：`test-vectors.json`。
- [x] **T012** 为 MODEL/TOOL/RETRIEVAL 条件属性建立校验。依赖：T010。证据：`test-vectors.json`。
- [x] **T013** 为 NOT_CAPTURED/CAPTURED 条件建立校验。依赖：T010。证据：`test-vectors.json`。
- [x] **T014** 为 CALCULATED/UNAVAILABLE Cost 建立校验。依赖：T010。证据：`test-vectors.json`。
- [x] **T015** 为未知核心字段拒绝、未知 Attribute 接受和 Attribute 类型/上限建立校验。依赖：T010。证据：正向扩展向量与 Schema 负例。

## Phase 2：JSON Schema 定稿（B2）

- [x] **T020** 定义 TraceBatch、Source 与 Resource Schema。依赖：T001。需求：FR-TEC-001、002、004。
- [x] **T021** 定义 TraceEnvelope、Status、Completion 与 Cost Schema。依赖：T020。需求：FR-TEC-005、017。
- [x] **T022** 定义 Span、Event、Link、Error 与 Attributes Schema。依赖：T020。需求：FR-TEC-003、006、008、016。
- [x] **T023** 定义 Content 的条件 Schema。依赖：T020。需求：FR-TEC-009、010。
- [x] **T024** 将 Trace 数、单 Trace Span 数、Attributes、Events、Links 等可表达上限写入 Schema。依赖：T020–T023。需求：FR-TEC-014。
- [x] **T025** 运行 T010–T015 并修复所有 Schema 问题。依赖：T010–T015、T020–T024。证据：2026-07-21 本地完整校验 PASS。

## Phase 3：语义 Validator 规格（B3）

- [x] **T030** 定义时间范围、Batch Span 总数、Content 序列化大小和 rootSpanId membership 规则。依赖：T003。需求：FR-TEC-005、014。
- [x] **T031** 定义跨服务、乱序父 Span、迟到 Span 和完成信号语义。依赖：T003。需求：FR-TEC-007。
- [x] **T032** 定义请求级 Idempotency-Key、digest、24 小时窗口和 409 冲突。依赖：T003。需求：FR-TEC-012、NFR-TEC-REL-001。
- [x] **T033** 定义 Span 业务键、规范 digest、DUPLICATE 和 SPAN_CONFLICT。依赖：T003。需求：FR-TEC-011。
- [x] **T034** 编写语义 validator 的平台无关测试向量（有效/错误输入及期望 code/path）。依赖：T030–T033。证据：9 个语义负例全部断言 code/path。

## Phase 4：OpenAPI 测试先行（B4）

- [x] **T040** 建立 OpenAPI 3.1.1 解析、lint 与外部 `$ref` 校验。依赖：T003。证据：`openapi-spec-validator` 0.9.0 PASS。
- [x] **T041** 校验 API Key、Idempotency-Key、GZIP 和 request body 断言。依赖：T040。证据：`validate_openapi_contract`。
- [x] **T042** 校验 202/207/400/401/409/413/415/429/500/503 response 覆盖。依赖：T040。证据：`EXPECTED_RESPONSES`。
- [x] **T043** 校验 response examples。依赖：T040。证据：accepted/partial/idempotency fixtures PASS。

## Phase 5：OpenAPI 与示例定稿（B5）

- [x] **T050** 定义 Trace Batch endpoint、API Key 与 Header。依赖：T020。需求：FR-TEC-001、012、014、NFR-TEC-SEC-001。
- [x] **T051** 定义 202/207 IngestionResponse、TraceResult、SpanResult 和 ItemError。依赖：T050。需求：FR-TEC-013、015。
- [x] **T052** 定义整体 ErrorResponse 与 400/401/409/413/415/429/500/503。依赖：T050。需求：FR-TEC-002、012、014、015。
- [x] **T053** 创建有效请求、成功响应、部分响应和幂等冲突示例。依赖：T050–T052。需求：FR-TEC-018。
- [x] **T054** 运行 T040–T043 并修复所有 OpenAPI/示例问题。依赖：T040–T043、T050–T053。证据：2026-07-21 本地完整校验 PASS。

## Phase 6：安全与映射（B6）

- [x] **T060** 定义 OTel Resource、Trace、SpanKind、Status、Event 和 Link 映射。依赖：T003。需求：FR-TEC-003、004、008。
- [x] **T061** 定义 GenAI MODEL/TOOL/RETRIEVAL 属性与内容型属性隔离。依赖：T060。需求：FR-TEC-006、008–010。
- [x] **T062** 定义持久化前脱敏边界、敏感错误与未知 Attribute 安全规则。依赖：T003。需求：FR-TEC-010、015、016、NFR-TEC-SEC-002。
- [x] **T063** 检查 TM-001、003、006–009、012、013、019 的 Contract 层覆盖。依赖：T062。证据：`checklists/security-review.md`。

## Phase 7：追踪与质量门

- [x] **T070** 建立平台需求到 Feature 需求的映射。依赖：T001。证据：`traceability.md`。
- [x] **T071** 建立 Feature Requirement → Contract → Task → Test 追踪。依赖：T020–T062。证据：`traceability.md`。
- [x] **T072** 建立 Specification、Architecture、Contract、Implementation Readiness checklists。依赖：T070–T071。
- [x] **T073** 执行 Markdown 本地链接、JSON/YAML 解析和 Schema example 校验，记录结果。依赖：T025、T054。证据：CI 统一校验入口 PASS。
- [x] **T074** 维护者批准 Specification Ready。依赖：T003、T072–T073。批准日期：2026-07-21。
- [x] **T075** 维护者批准 Architecture Ready。依赖：T004、T063、T074。批准日期：2026-07-21。
- [x] **T076** 维护者批准 Contract Ready 并将 Feature 状态更新为 Accepted。依赖：T025、T054、T075。批准日期：2026-07-21。

## 后续 Feature（不属于本任务）

- Spring Boot Starter：实现采集、队列、批量、GZIP 与重试。
- Trace Ingestion：实现认证、两级校验、幂等、脱敏和 202/207。
- Trace Storage/Query：实现聚合、分区、保留与查询。
- Trace Console：实现列表、执行树、瀑布图和 Content 状态展示。
