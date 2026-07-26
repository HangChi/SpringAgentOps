# SpringAgentOps

面向 Spring AI 应用的开源 Agent 可观测、评测与回归检查平台。

[![Contract Validation](https://github.com/HangChi/SpringAgentOps/actions/workflows/contracts.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/contracts.yml)
[![Starter Acceptance](https://github.com/HangChi/SpringAgentOps/actions/workflows/starter.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/starter.yml)
[![Frontend Validation](https://github.com/HangChi/SpringAgentOps/actions/workflows/frontend.yml/badge.svg)](https://github.com/HangChi/SpringAgentOps/actions/workflows/frontend.yml)
![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![React 19](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)

SpringAgentOps 不负责 Agent 编排。它关注 Agent 上线后的工程问题：还原模型与工具调用链路、定位失败、用固定数据集重复评测、比较 Baseline 与 Candidate，并逐步把质量门接入 Pull Request。

[能力](#核心能力) · [快速开始](#快速开始) · [架构](#架构) · [项目状态](#项目状态) · [文档](#文档)

> [!IMPORTANT]
> 项目仍处于纵向切片开发阶段，并非完整生产发行版。仓库已有可验证的 SDK、Starter、后端领域模块和 Trace Console，但尚未提供可一键启动的生产宿主应用或 Docker Compose。Trace Query、Dataset 与 Evaluation API 在宿主应用未提供 Project authorizer 时默认拒绝访问。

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

### 前置条件

- Git
- Java 21；Java 构建使用仓库内 Maven Wrapper
- Python 3.12；用于机器契约校验
- Node.js 22 与 pnpm 11.9；用于 Trace Console
- Docker；仅 MySQL Testcontainers 集成测试需要

### 1. 获取代码

```bash
git clone https://github.com/HangChi/SpringAgentOps.git
cd SpringAgentOps
```

### 2. 验证 Java 模块

Linux/macOS：

```bash
./mvnw --batch-mode --no-transfer-progress test
```

Windows PowerShell：

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress test
```

要运行 Starter 的完整兼容性、性能和 HTTP stub 验收：

```bash
./mvnw --batch-mode --no-transfer-progress -Pstarter-acceptance verify
```

### 3. 验证机器契约

```bash
python -m pip install --requirement tools/contract-validation/requirements.txt
python tools/contract-validation/validate_contracts.py
```

### 4. 启动 Trace Console

```bash
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

Vite 默认监听 `http://127.0.0.1:4173`。Console 通过同源 `/api/v1` 请求 Trace Query API；本地联调时需要由宿主应用或反向代理提供该 API。组件测试和浏览器测试使用仓库内 fixture，不依赖已运行的后端。

> [!TIP]
> 如果你只想验证 Spring Boot Starter，可直接运行 `starter-acceptance` Profile。它使用本地 HTTP stub，不需要真实 Ingestion 服务、Project API Key 或 Docker。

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
| `013–015` PR Check、Security、Open-source packaging | Draft / 待实现 |

当前优先级是把 Quality Gate 接入 GitHub Pull Request 回归闭环，然后补齐安全加固和开源发行包装。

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
