# MySQL 8.0+ 存储基线设计

- 状态：已批准，待实施
- 日期：2026-07-21
- 决策范围：以 MySQL 8.0+ 替换尚未实现的 PostgreSQL 存储基线

## 1. 背景

SpringAgentOps 当前处于规格与项目基线阶段。仓库只有 SDK、Spring AI 适配和 Spring Boot Starter 的早期实现，尚无服务端数据库实现、DDL 或生产数据，因此本次变更不涉及数据迁移或兼容旧数据库。

既有平台规格将 PostgreSQL 作为 MVP 的事务数据库，并要求 Trace/Span 按时间分区。项目现在改用 MySQL 8.0+。MySQL 要求分区表达式涉及的列出现在每个唯一键中；直接按时间分区会削弱 `(project_id, trace_id, span_id)` 跨时间唯一这一核心幂等约束。MVP 因此优先保证正确性和实现简洁性，不启用物理分区。

## 2. 目标与非目标

### 目标

- 将默认事务数据库统一为 MySQL 8.0+。
- 使用 InnoDB、`utf8mb4`、Flyway 和 MySQL Testcontainers 建立实现基线。
- 保持 Project 隔离、Trace/Span 并发幂等、Transactional Outbox、租约恢复和保留清理语义。
- 清除 PostgreSQL 专属的分区、类型、SQL 和实现命名假设。
- 使 README、ADR、平台文档和 Feature 规格相互一致。

### 非目标

- 本次不实现数据库适配器、DDL、Repository 或 Docker Compose。
- 不支持 PostgreSQL/MySQL 双数据库运行。
- 不在 MVP 引入 ClickHouse、应用层月表或分库分表。
- 不迁移生产数据；仓库当前没有已部署数据库。

## 3. 方案

默认部署使用 MySQL 8.0+ 和本地文件 ContentStore。业务事务数据、Outbox、评测状态及 Trace/Span 元数据保存在 InnoDB 普通表中，大型内容继续通过可替换的 ContentStore 管理。

所有数据库变更由 Flyway 管理。生产环境禁止由 ORM 自动创建或修改 Schema。数据库连接、健康检查和 Compose 配置在对应 Feature 实施时加入，而不是提前加入当前 Starter。

## 4. 数据正确性与并发

- Trace/Span 业务键继续包含 `project_id`，避免跨 Project 冲突或越权。
- Span 使用数据库联合唯一约束保证 `(project_id, trace_id, span_id)` 只接受首个值。
- 并发写入采用“尝试插入；遇到重复键后读取既有 digest”的流程：digest 相同返回 `DUPLICATE`，不同返回 `SPAN_CONFLICT`，不得覆盖首个值。
- Request idempotency、GitHub delivery 和其他幂等记录同样由数据库唯一约束收敛，不依赖 JVM 进程锁。
- 业务状态与 Outbox 记录在同一个 InnoDB 事务内提交。
- Worker 使用带租约、attempt、next-attempt 和 terminal-error 的持久状态；领取队列记录采用 `SELECT ... FOR UPDATE SKIP LOCKED` 或经集成测试证明等价的原子机制。
- 若部署 MySQL 复制，使用 row-based replication，避免 `SKIP LOCKED` 与 statement-based replication 的不安全组合。

## 5. 查询、保留和容量策略

MVP 的 Trace/Span 表不做物理分区。列表和详情查询必须包含 `project_id` 与合理时间范围，并建立匹配访问路径的复合索引。大字段不进入列表查询。

保留清理使用按主键或时间游标推进的有界批次删除，限制单事务行数和持续时间；任务可恢复、可重试并公开 backlog、失败次数和清理延迟指标。删除 Trace 后，关联 ContentStore 对象最终必须清理，Evaluation summary 独立保留。

只有当写入吞吐、查询延迟、表规模或清理成本持续超过已定义 SLO 时，才基于基准测试提交新的存储 ADR。候选方案包括 MySQL 分区身份表/数据表拆分、归档存储或 ClickHouse；不得仅凭预计规模提前引入。

## 6. MySQL 兼容基线

- 支持范围为 MySQL Community Server 8.0+，存储引擎为 InnoDB。
- 默认字符集为 `utf8mb4`；标识符、digest、幂等键等需要精确比较的列使用二进制类型或明确的二进制排序规则，避免大小写折叠。
- 时间统一按 UTC 持久化和解释；应用与连接初始化显式设置时区。
- SQL 不依赖 MySQL 8.4 专属能力，也不依赖 MariaDB 行为。
- Schema、索引、锁行为和迁移必须在支持范围内的 MySQL 8.0 Testcontainers 基线上验证。

## 7. 文档与规格修改范围

实施时更新以下内容：

- 将 ADR-0003 重命名为 MySQL-first TraceStore，并更新 ADR 索引和所有引用。
- 更新根 README、平台 PRD、平台规格、架构、威胁模型和文档索引中的数据库名称及部署拓扑。
- 更新 Trace Storage 的 spec、plan、tasks、quickstart、traceability、clarification、data model 和 readiness checklist。
- 更新 Starter、Ingestion、Trace Query、Dataset、Evaluation 和开源部署 Feature 中的数据库边界、测试容器与并发描述。
- 将 `PostgreSqlTraceStore` 等实现示例重命名为 `MySqlTraceStore`。
- 保留通用的 Flyway、JDBC、Repository 边界、ContentStore 和 Transactional Outbox 设计。

修改后，仓库中不应再有把 PostgreSQL 描述为当前基线的文字；仅允许在 ADR 的历史方案对比中作为未采用备选项出现。

## 8. 验证

- 全仓扫描 PostgreSQL、Postgres、`PostgreSql`、`jdbc:postgresql` 和 PostgreSQL Testcontainers 残留，并人工核对允许保留的历史对比。
- 全仓扫描“分区表”“partition”“`SKIP LOCKED`”等内容，确保它们符合本设计，而不是沿用旧假设。
- 运行现有 Maven 测试和契约验证，证明文档变更未影响 Starter/SDK 基线。
- 后续数据库实现必须加入 MySQL Testcontainers 的全新迁移、升级迁移、并发重复、冲突、租约恢复、批量保留和跨 Project 负向测试。

## 9. 风险与缓解

- 普通表长期可能变大：通过 Project/时间复合索引、有界查询、批量保留、容量指标和明确的退出条件控制。
- MySQL 锁与事务行为可能导致死锁：事务保持短小，按稳定顺序访问记录，对可重试死锁实施有界重试并做并发集成测试。
- 宽泛的 8.0+ 可能出现小版本差异：避免补丁版本专属语法，在 CI 中固定一个受支持的 8.0 基线，并允许额外版本矩阵验证。
- 文档替换可能掩盖 PostgreSQL 专属假设：采用语义扫描和逐项规格审查，而不是机械字符串替换。

## 10. 成功标准

- 所有当前架构与 Feature 文档一致声明 MySQL 8.0+ 为唯一默认事务数据库。
- MVP 不再要求 Trace/Span 物理分区，同时保持跨时间幂等唯一性。
- Outbox、Worker、保留清理和 ContentStore 原子边界在 MySQL 语境下定义清楚。
- 当前 SDK/Starter 不新增数据库运行时依赖。
- 现有测试与契约验证全部通过。
