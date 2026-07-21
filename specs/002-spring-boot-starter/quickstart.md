# Spring Boot Starter Quick Start（规格预览）

- Feature ID：`002-spring-boot-starter`
- 状态：Accepted（Artifact 尚未发布）
- 说明：公共配置预览；Artifact 尚未发布

## 1. 添加依赖

计划中的 Maven 坐标：

```xml
<dependency>
  <groupId>io.springagentops</groupId>
  <artifactId>spring-agentops-spring-boot-starter</artifactId>
  <version>0.0.1-SNAPSHOT</version>
</dependency>
```

Gradle：

```kotlin
implementation("io.springagentops:spring-agentops-spring-boot-starter:0.0.1-SNAPSHOT")
```

## 2. 显式启用

```yaml
springagentops:
  enabled: true
  endpoint: https://localhost:8443
  api-key: ${SPRINGAGENTOPS_API_KEY}
  environment: development
  service-name: ${spring.application.name}
  export:
    batch:
      max-traces: 50
      max-spans: 512
    interval: 5s
    gzip: true
    queue:
      capacity: 8192
      full-policy: DROP_OLDEST
```

不要把真实 API Key 写入 `application.yml`、命令历史、Issue 或测试 fixture。未设置 `springagentops.enabled=true` 时 Starter 保持关闭。

## 3. 默认内容保护

默认配置等价于：

```yaml
springagentops:
  capture:
    content: false
```

此时模型输入/输出和工具参数/结果都导出为 `NOT_CAPTURED`。显式开启内容采集时同时配置脱敏规则：

```yaml
springagentops:
  capture:
    content: true
    redaction:
      fixed-field-names: [password, token, authorization, cookie]
      regex:
        - '(?i)bearer\s+[a-z0-9._-]+'
```

服务端仍会再次执行 Project 脱敏策略。

## 4. 故障行为

- Ingestion 不可达：业务请求不失败，后台有界重试；
- 队列满：按策略丢弃并增加指标；
- 401/409/413：停止该批重试并输出不含秘密的错误类别；
- 207：记录部分结果，不自动重试整个 batch；
- 应用关闭：最多等待配置的 shutdown timeout。

## 5. 本地规格验证

在实现前，配置表、公共接口和映射见：

- [配置契约](contracts/configuration.md)
- [公共 API 契约](contracts/public-api.md)
- [Observation 映射](contracts/observation-mapping.md)
- [001 Trace Event Contract](../001-trace-event-contract/spec.md)

实现完成后的 Quick Start 必须使用 HTTP stub 或 Docker Compose Ingestion 验证一个 ChatModel 成功调用、一个 Tool 失败和默认不采集内容三个场景。
