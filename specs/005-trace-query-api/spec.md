# Feature Specification：Trace Query API

- Feature ID：`005-trace-query-api`
- 状态：Implemented / Contract Validated
- 创建日期：2026-07-21
- 依赖：004、001；Identity/Project authorization port

## 目的与边界

为 Project 用户提供稳定、分页、隔离且适合 Console 的 Trace 列表、详情、Span 树数据和按需 Content API。包含查询契约、过滤、排序、投影、授权和性能边界；不实现 React UI、用户登录 IdP、Ingestion 或存储写入。

## 需求

- **FR-TQ-001** 按 Project 与时间范围查询 Trace，默认倒序、稳定 cursor pagination。
- **FR-TQ-002** 支持状态、Environment、Service、Agent、模型、Tool、最低耗时和精确 Trace ID 过滤。
- **FR-TQ-003** 列表返回开始时间、Service、Agent、状态、耗时、Token 和估算费用，不返回大型 Content/完整 Span。
- **FR-TQ-004** 详情返回 Trace 摘要与构造执行树所需的全部 Span metadata、parent、时间和状态。
- **FR-TQ-005** Content 通过独立按需 endpoint 获取，明确区分 NOT_CAPTURED、CAPTURED_EMPTY、AVAILABLE、EXPIRED/DELETED。
- **FR-TQ-006** 未知/乱序 parent 不得使详情失败；以 orphan group 和确定排序表示。
- **FR-TQ-007** 所有路径由服务端 `ProjectAccessAuthorizer` 校验，Repository 查询强制 Project scope。
- **FR-TQ-008** 错误使用统一 problem schema；不存在和无权访问均不得泄露跨 Project 资源存在性。
- **FR-TQ-009** cursor 与过滤条件绑定且有完整性保护，禁止跨查询重用导致漏权或错页。
- **NFR-TQ-PERF-001** 不含 Content 的列表 P95 <500 ms，详情 P95 <1 s，在约定规模数据集验证。
- **NFR-TQ-SEC-001** Content response 禁止缓存到 shared cache，日志不含内容；覆盖 IDOR 与 opaque reference。
- **NFR-TQ-TEST-001** 公开 HTTP 行为按纵向 TDD 实现，使用 MySQL 8.0 Testcontainers 与授权 fake，并验证 Project/时间复合索引访问路径。

## 验收

时间/多过滤组合分页无重复遗漏；详情正确构造多根/orphan/迟到 Span；列表 SQL 不读取 content；NOT_CAPTURED 与空内容可区分；跨 Project 请求统一 404/forbidden policy；过期 content 返回明确状态；性能预算、排序稳定性和 cursor 篡改测试通过。

身份提供方不在本 Feature；只依赖已认证 principal + authorizer port。测试仅使用 authorizer fake，生产缺省 authorizer 永远拒绝访问，直至应用提供真实实现。OpenAPI、查询计划基准和自动化 Gate 已落地。
