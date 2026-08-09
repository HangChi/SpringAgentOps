<h1 align="center">SpringAgentOps</h1>

> Project console: open `http://127.0.0.1:8080/projects/project-alpha/overview`. Local mode maps the local user to Project `OWNER` without OIDC. All Dataset, Evaluation, Baseline, Quality Gate, GitHub, API Key, security policy, retention, and audit screens use authorized backend APIs. Raw managed API Keys are displayed once and are never stored by the browser. See the [Project console guide](docs/guides/console.md).

<div align="center">

<strong>面向 Spring AI 应用的开源、自托管 Agent 可观测、评测与回归检查平台</strong>

观察 Agent · 评测 Agent · 比较 Agent · 治理 Agent

[![Contract Validation](https://github.com/HangChi/SpringAgentOps/actions/workflows/contracts.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/contracts.yml)
[![Starter Acceptance](https://github.com/HangChi/SpringAgentOps/actions/workflows/starter.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/starter.yml)
[![Frontend Validation](https://github.com/HangChi/SpringAgentOps/actions/workflows/frontend.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/frontend.yml)
[![Documentation](https://github.com/HangChi/SpringAgentOps/actions/workflows/docs.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/docs.yml)

![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![Spring AI 1.1](https://img.shields.io/badge/Spring_AI-1.1-6DB33F?logo=spring&logoColor=white)
![React 19](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
[![Apache License 2.0](https://img.shields.io/badge/License-Apache_2.0-D22128?logo=apache&logoColor=white)](LICENSE)

[核心能力](#核心能力) · [快速开始](#快速开始) · [接入 Starter](#在-spring-ai-应用中使用-starter) ·
[架构](#架构) · [项目状态](#项目状态) · [文档](#文档)

</div>

SpringAgentOps 不负责编排 Agent。它聚焦 Agent 上线后的工程问题：还原模型、工具和检索调用链路，
用固定数据集重复评测，比较 Baseline 与 Candidate，并将可解释的质量门接入 Pull Request。

<p align="center">
  <img
    src="frontend/e2e/trace-console.spec.ts-snapshots/trace-list-chromium.png"
    alt="SpringAgentOps Trace Console"
    width="900"
  />
</p>

> [!IMPORTANT]
> SpringAgentOps 当前是开发预览版，不提供生产 SLA。仓库内的 local 模式是单 Project、无 OIDC
> 的本地体验配置，不能直接用于生产。生产部署仍需由宿主提供 OIDC、Project authorizer、
> secret store、TLS、备份与监控。

## 核心能力

- **Trace 可观测性**：采集 Agent、模型、工具和检索 Span，通过执行树、时间瀑布、
  Token 与费用信息定位失败和性能瓶颈。
- **安全采集**：模型与工具内容默认不采集；显式开启后，在入队和持久化前执行不可逆脱敏。
- **可重复评测**：用不可变 Dataset Version、持久化 Evaluation Run 和九类确定性 Evaluator
  建立可复现的评测流程。
- **Baseline 与质量门**：比较成功率、评分、成本、延迟、覆盖率和逐 Case 变化，输出
  `PASSED`、`FAILED` 或 `NOT_EVALUATED`。
- **GitHub 回归检查**：验签并幂等处理 GitHub App webhook，将可信事件转换为评测、
  Comparison 和 Check Run。
- **契约优先**：用 OpenAPI 3.1、JSON Schema、测试向量和追踪矩阵约束 SDK、后端与前端的一致性。

## 快速开始

本地体验使用确定性的 mock Agent，不需要模型账号或付费云服务。

### 前置条件

- Git 2.43+
- Docker Engine 26+ 与 Docker Compose v2
- Python 3.12+
- 至少 4 GB 可用内存和 5 GB 可用磁盘

### 启动平台并生成第一条 Trace

```bash
git clone https://github.com/HangChi/SpringAgentOps.git
cd SpringAgentOps
python tools/quickstart/init_env.py
docker compose up --build --detach
docker compose --profile mock run --rm mock-agent
```

看到 `MODEL trace verified: ...` 后，打开
<http://127.0.0.1:8080/projects/project-alpha/traces>。列表中应出现 `quickstart-agent`；
MySQL、后端和 ContentStore 只在 Compose 网络内运行，宿主机仅暴露
`127.0.0.1:8080`。

> [!TIP]
> 可选 Ollama 路径、持久化验证、凭据轮换、常见故障和清理命令见
> [十分钟 Quick Start](docs/getting-started/quickstart.md)。

停止服务但保留 Trace 数据：

```bash
docker compose down
```

## 在 Spring AI 应用中使用 Starter

Starter 尚未发布到公共 Maven 仓库。先在当前仓库构建并安装本地快照：

```bash
./mvnw -pl sdk/spring-agentops-spring-boot-starter -am install
```

然后在 Spring Boot 应用中添加依赖：

```xml
<dependency>
  <groupId>io.springagentops</groupId>
  <artifactId>spring-agentops-spring-boot-starter</artifactId>
  <version>0.0.1-SNAPSHOT</version>
</dependency>
```

Starter 默认关闭，且默认不采集模型和工具内容：

```yaml
springagentops:
  enabled: true
  endpoint: http://127.0.0.1:8080/api/v1/ingestion/traces:batch
  api-key: ${SPRINGAGENTOPS_API_KEY}
  environment: development
  service-name: ${spring.application.name}
  capture:
    content: false
```

> [!WARNING]
> 不要把真实 API Key 写入配置文件、测试 fixture、Issue 或命令历史。完整配置、队列满策略、
> 重试行为和内容脱敏规则见 [Starter Quick Start](specs/002-spring-boot-starter/quickstart.md)。

## 架构

```mermaid
flowchart LR
    App["Spring AI application"] --> Starter["SpringAgentOps Starter"]
    Starter --> Queue["Bounded telemetry queue"]
    Queue --> Ingestion["Trace Ingestion API"]
    Ingestion --> Store["MySQL + ContentStore"]
    Store --> Query["Trace Query API"]
    Query --> Console["React Trace Console"]

    Dataset["Immutable dataset versions"] --> Runner["Evaluation Runner"]
    Runner --> Evaluators["Built-in evaluators"]
    Evaluators --> Comparison["Baseline comparison"]
    Comparison --> Gate["Versioned quality gate"]

    GitHub["GitHub App webhooks"] --> Inbox["Verified inbox / outbox"]
    Inbox --> Runner
    Gate --> Check["GitHub Check Run"]
```

| 层级 | 当前实现 |
| --- | --- |
| Java SDK | 框架无关核心、Spring AI Observation 适配、Spring Boot Starter |
| 后端 | Spring Boot 模块化单体、Spring JDBC、Flyway、MySQL 8.0+ |
| 前端 | React 19、TypeScript、Vite、TanStack Query、OpenAPI 生成类型 |
| 数据契约 | OpenTelemetry 对齐的 Trace、OpenAPI 3.1、JSON Schema |
| 验证 | JUnit 5、Testcontainers、ArchUnit、WireMock、Vitest、Playwright |

后端按 feature package 划分，禁止跨模块直接访问内部 Repository。大型内容通过可替换的
`ContentStore` 管理，Trace 写入使用事务与 Outbox 协调。设计细节见
[平台架构](specs/000-platform/architecture.md)和 [ADR 索引](adr/README.md)。

## 项目状态

| 范围 | 当前状态 |
| --- | --- |
| Trace 链路 | Starter、Ingestion、Storage、Query 和 React Console 纵向链路已实现 |
| Evaluation | Dataset、Runner、九类确定性 Evaluator、Comparison 和 Quality Gate 后端能力已实现 |
| GitHub 集成 | GitHub App Foundation 与 PR Check 已实现；生产凭证和授权器需由宿主注入 |
| 安全与交付 | Project 隔离、API Key、审计、保留策略、CI 校验和发布 dry-run 已实现 |
| 发布 | Artifact 尚未公开发布；稳定性与兼容承诺从首个 release tag 开始 |

功能实现以 `specs/001` 至 `specs/015` 的规格、契约和追踪矩阵为事实来源。

## 仓库结构

```text
backend/       Trace、Dataset、Evaluation、GitHub 与安全模块
sdk/           Java SDK、Spring AI 适配和 Spring Boot Starter
frontend/      React Trace Console
specs/         平台与 Feature 规格、契约、任务和追踪矩阵
tools/         契约、文档、安全和发布校验工具
adr/           架构决策记录
docs/          使用、运维、参考与项目治理文档
```

## 开发与验证

Java、契约、文档和前端的常用验证命令：

```bash
./mvnw --batch-mode --no-transfer-progress test
python tools/contract-validation/validate_contracts.py
python -m unittest tools/docs/test_documentation_delivery.py
cd frontend
pnpm install --frozen-lockfile
pnpm test
pnpm build
```

涉及 MySQL 的 `*IntegrationTest` 需要 Docker。完整开发约束、按模块测试方式和 PR 要求见
[贡献指南](CONTRIBUTING.md)与[贡献者开发路径](docs/contributing/development.md)。

## 文档

| 主题 | 入口 |
| --- | --- |
| 上手体验 | [十分钟 Quick Start](docs/getting-started/quickstart.md) |
| 产品与架构 | [平台愿景](specs/000-platform/vision.md) · [平台架构](specs/000-platform/architecture.md) |
| 功能使用 | [功能指南](docs/guides/features.md) |
| API 与 SDK | [API、Schema 与 SDK Reference](docs/reference/api-and-sdk.md) |
| 规格与契约 | [Feature 规格索引](specs/README.md) |
| 部署运维 | [运维手册](docs/operations/runbook.md) |
| 兼容性 | [版本兼容、迁移和弃用](docs/reference/compatibility.md) |
| 项目文档 | [文档总索引](docs/README.md) |

一般问题请查阅[支持渠道](docs/support.md)；安全漏洞必须按[安全策略](SECURITY.md)私密报告。
