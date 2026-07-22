# Spring Boot Starter 发布兼容说明

- Feature：`002-spring-boot-starter`
- Artifact：`io.springagentops:spring-agentops-spring-boot-starter:0.0.1-SNAPSHOT`
- 最后验证：2026-07-22

## 支持范围

| 组件 | 承诺范围 | 本次运行版本 |
|---|---|---|
| Java | 21 | 21.0.11 |
| Spring Boot | `[3.5.0,3.6.0)` | 3.5.14 |
| Spring AI | `[1.1.0,1.2.0)` | 1.1.0、1.1.7 |
| Trace Event Contract | 1.x | 1.0.0 |

Spring AI 1.1.0 是当前支持线最低 patch，1.1.7 是当前契约固定的最新受支持 patch。两者都使用同一源码和公共 Observation API 通过完整 reactor 测试。patch 缺少可选元数据时允许省略对应字段，不使用反射读取内部状态。

Spring AI 2.x milestone 不属于本发布兼容承诺；引入 2.x 需要独立兼容 Feature 或明确的主版本评审。Spring Boot 3.6+、Java 22+ 也未在此版本声明支持。

## 可复现验证

```bash
./mvnw --batch-mode --no-transfer-progress -Pstarter-acceptance verify
```

profile 从 `contracts/compatibility-matrix.json` 读取 `1.1.0`、`1.1.7`，分别调用 Maven Wrapper 执行全仓 `test`，并在外层 reactor 继续执行性能、阻塞和 HTTP Quick Start 验收。每个兼容格有 5 分钟硬超时；任一进程非零退出即使 `verify` 失败。

CI 的 `.github/workflows/starter.yml` 另外将两个版本拆成独立 job，便于直接识别失败 patch；current-patch job 执行完整 `starter-acceptance` profile。

## 升级与回滚

- 升级 Spring AI 1.1.x patch：先更新 `compatibility-matrix.json` 的最新值，再运行完整验收；不得只修改根 POM。
- 提高最低 patch：属于兼容承诺变更，必须更新 clarification、契约、测试矩阵和发布说明。
- 兼容回归时可设置 `springagentops.enabled=false` 或移除 Starter；不得通过同步 HTTP 上报、关闭内容保护或运行时反射规避回归。
