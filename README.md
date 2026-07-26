# SpringAgentOps

面向 Spring AI 应用的开源 Agent 可观测、评测与回归检查平台。

[![Contract Validation](https://github.com/HangChi/SpringAgentOps/actions/workflows/contracts.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/contracts.yml)
[![Starter Acceptance](https://github.com/HangChi/SpringAgentOps/actions/workflows/starter.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/starter.yml)
[![Frontend Validation](https://github.com/HangChi/SpringAgentOps/actions/workflows/frontend.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/frontend.yml)
[![Documentation](https://github.com/HangChi/SpringAgentOps/actions/workflows/docs.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/docs.yml)
![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![React 19](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)

SpringAgentOps 不负责 Agent 编排。它关注 Agent 上线后的工程问题：还原模型与工具调用链路、定位失败、用固定数据集重复评测、比较 Baseline 与 Candidate，并逐步把质量门接入 Pull Request。

[能力](#核心能力) · [快速开始](#快速开始) · [架构](#架构) · [项目状态](#项目状态) · [文档](#文档) · [License](#license)

> [!IMPORTANT]
> 项目仍处于开发版，不提供生产 SLA。仓库提供面向本地体验的 Docker Compose、mock Agent 和可选
> Ollama 路径；local 模式是单 Project、无 OIDC 的显式开发配置，不可直接用于生产。生产默认仍要求
> 宿主提供 OIDC、Project authorizer、secret store、TLS 和备份。

## 核心能力

- **Trace 可观测性**：采集 Agent、模型、工具与检索 Span，通过执行树和时间瀑布定位问题。
- **安全采集**：默认不采集模型和工具内容；显式开启后，在进入队列和持久化前执行脱敏。
- **Dataset 管理**：提供项目隔离的 Dataset、不可变 Version，以及原子 JSONL 导入和导出。
- **Evaluation Runner**：运行持久化异步评测任务，支持预算、取消、租约恢复和安全的 Agent endpoint 策略。
- **内置 Evaluator**：提供九类确定性评估器、版本化 Registry 和可审计的结果快照。
- **Baseline Comparison**：比较成功率、评分、成本、延迟、覆盖率和逐 Case 变化，结果不可变且可重放。
- **Quality Gate**：用版本化封闭规则评估 Comparison，返回确定且可解释的 PASSED、FAILED 或 NOT_EVALUATED。
- **GitHub App Foundation**：同步 App installation，安全绑定 Project/Repository，以 raw-body
  HMAC 验证和 Delivery 幂等接收 webhook，并按仓库范围签发短期 installation token。
- **契约优先**：以 OpenAPI、JSON Schema、测试向量和追踪矩阵约束 SDK、后端与前端的一致性。

## 快速开始

主路径只需要 Git、Python 3.12+、Docker Engine 26+ 和 Compose v2，不需要模型账号。

### 1. 获取代码

```bash
git clone https://github.com/HangChi/SpringAgentOps.git
cd SpringAgentOps
```

### 2. 启动本地平台并激活 mock Agent

```bash
python tools/quickstart/init_env.py
docker compose up --build --detach
docker compose --profile mock run --rm mock-agent
```

看到 `MODEL trace verified: ...` 后打开
<http://127.0.0.1:8080/projects/project-alpha/traces>。MySQL、后端和本地 ContentStore 都在 Compose
内部，只暴露 loopback Console 端口；停止/重启不会丢失 Trace。

> [!TIP]
> Ollama、持久化验证、端口/凭据排障和清理命令见[十分钟 Quick Start](docs/getting-started/quickstart.md)。

## 在 Spring AI 应用中使用 Starter

Artifact 尚未发布到公共仓库。当前可在本地 reactor 中使用以下坐标：

```xml
<dependency>
  <groupId>io.springagentops</groupId>
  <artifactId>spring-agentops-spring-boot-starter</artifactId>
  <version>0.0.1-SNAPSHOT</version>
</dependency>
```

Starter 默认关闭，且默认不采集内容：

```yaml
springagentops:
  enabled: true
  endpoint: https://springagentops.example/api/v1/ingestion/traces:batch
  api-key: ${SPRINGAGENTOPS_API_KEY}
  environment: development
  service-name: ${spring.application.name}
  capture:
    content: false
```

不要把真实 API Key 写入配置文件、测试 fixture、Issue 或命令历史。完整配置、队列策略、重试行为和内容脱敏规则见 [Starter Quick Start](specs/002-spring-boot-starter/quickstart.md)。

## 架构

```mermaid
flowchart LR
    A["Spring AI application"] --> B["SpringAgentOps Starter"]
    B --> C["Bounded telemetry queue"]
    C --> D["Trace Ingestion API"]
    D --> E["MySQL trace store"]
    E --> F["Trace Query API"]
    F --> G["React Trace Console"]
    H["Dataset versions"] --> I["Evaluation Runner"]
    I --> J["Built-in evaluators"]
    J --> K["Baseline comparison"]
    K --> L["Versioned quality gate"]
    M["GitHub App webhooks"] --> N["Verified inbox / outbox"]
    N --> L
```

| 层级 | 当前实现 |
| --- | --- |
| Java SDK | 框架无关核心、Spring AI Observation 适配、Spring Boot Starter |
| 后端 | Spring Boot 模块化单体组件、Spring JDBC、Flyway、MySQL 8.0+ |
| 前端 | React 19、TypeScript、Vite、TanStack Query、OpenAPI 生成类型 |
| 契约 | OpenAPI 3.1、JSON Schema、示例与正反测试向量 |
| 验证 | JUnit 5、Testcontainers、ArchUnit、WireMock、Vitest、Playwright |

后端按 feature package 划分，并禁止跨模块直接访问内部 Repository。大型内容通过可替换的 `ContentStore` 管理，Trace 写入使用事务与 Outbox 协调。详细设计见[平台架构](specs/000-platform/architecture.md)和 [ADR 索引](adr/README.md)。

## 仓库结构

```text
backend/       Trace ingestion、storage、query、dataset 与 evaluation 模块
sdk/           Java SDK、Spring AI 适配和 Spring Boot Starter
frontend/      React Trace Console
specs/         平台与 Feature 规格、契约、任务和追踪矩阵
tools/         机器契约校验工具
adr/           架构决策记录
docs/          平台文档与设计索引
```

## 项目状态

| 范围 | 状态 |
| --- | --- |
| `001` Trace Event Contract | 已实现并验证 |
| `002` Spring Boot Starter | 已实现；Artifact 尚未公开发布 |
| `003–005` Ingestion、Storage、Query | 后端纵向切片已实现 |
| `006` React Trace Console | 列表、过滤、详情、执行树/瀑布和按需 Content 已实现 |
| `007–011` Dataset、Evaluation、Evaluator、Comparison、Quality Gate | 后端纵向切片已实现 |
| `012` GitHub App Foundation | 已实现；等待宿主注入安全凭证与 Project authorizer |
| `013–015` PR Check、Security、Open-source packaging | 已实现并验证 |

`main` 文档描述开发版；稳定性与兼容承诺从首个 release tag 开始。

## 文档

- [平台愿景与 PRD](specs/000-platform/prd.md)
- [平台架构](specs/000-platform/architecture.md)
- [Feature 规格索引](specs/README.md)
- [平台文档索引](docs/README.md)
- [Trace Event Contract](specs/001-trace-event-contract/contracts/README.md)
- [Trace Query OpenAPI](specs/005-trace-query-api/contracts/trace-query.openapi.yaml)
- [Dataset OpenAPI](specs/007-dataset-management/contracts/dataset.openapi.yaml)
- [Evaluation Runner OpenAPI](specs/008-evaluation-runner/contracts/evaluation-runner.openapi.yaml)
- [Baseline Comparison Quick Start](specs/010-baseline-comparison/quickstart.md)
- [Quality Gate Quick Start](specs/011-quality-gate/quickstart.md)
- [GitHub App Foundation Quick Start](specs/012-github-app/quickstart.md)
- [项目工程原则](.specify/memory/constitution.md)
- [十分钟 Quick Start](docs/getting-started/quickstart.md)
- [功能指南](docs/guides/features.md)
- [API、Schema 与 SDK Reference](docs/reference/api-and-sdk.md)
- [运维手册](docs/operations/runbook.md)
- [贡献者开发路径](docs/contributing/development.md)
- [发布流程](docs/releases/release-process.md)

## 支持、安全与治理

一般问题和使用支持见[支持渠道](docs/support.md)，漏洞必须按[安全策略](SECURITY.md)私密报告，
社区参与遵循[行为准则](CODE_OF_CONDUCT.md)，项目决策见[治理](docs/governance.md)。

## License

SpringAgentOps 使用 [Apache License 2.0](LICENSE)。
