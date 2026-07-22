# Trace Storage Quick Start

前置条件：JDK 21 与可用的 Docker 引擎。测试会启动 MySQL 8.4，先迁移到 Flyway V1，
再升级到 V2，然后执行首次/重复/冲突写入、50 路并发、乱序 Span、内容补偿、请求幂等、
查询计划与保留故障测试。

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd -pl backend '-Dtest=MysqlTraceStorageIntegrationTest' test
```

成功标准：11 个 MySQL 场景全部通过、无跳过。完整仓库回归使用：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd test
```

关键运行配置：`springagentops.trace.storage.content-root` 指向本地 ContentStore 根目录；
`springagentops.trace.storage.outbox-max-attempts` 控制 finalize 进入死信前的最大尝试次数。
