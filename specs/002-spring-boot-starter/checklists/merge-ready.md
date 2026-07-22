# Merge Ready Checklist

- Feature：`002-spring-boot-starter`
- Gate 状态：Passed（2026-07-22）

- [x] T001–T093 全部完成并在 `tasks.md` 中关联可执行证据。
- [x] Java 21、Spring Boot 3.5.x、Spring AI 1.1.x 支持边界未改变。
- [x] Spring AI `1.1.0` 与 `1.1.7` 完整 reactor 测试通过。
- [x] 同步路径 10,000 样本增量 P95=16 µs、P99=46 µs，低于 1 ms/5 ms 门槛。
- [x] transport 阻塞时业务线程仍按时完成，网络只发生在 `springagentops-export` worker。
- [x] HTTP stub 的 MODEL 成功、TOOL 失败和默认不采集内容三场景全部通过。
- [x] HTTP 请求验证 GZIP、API-key header 存在、Idempotency-Key 和 001 Schema；未使用真实凭据。
- [x] 普通测试 121 个与 acceptance IT 6 个通过，无失败或跳过。
- [x] 机器契约校验通过 13 个 JSON/YAML、87 个本地 Markdown 链接及 GitHub Actions workflow。
- [x] 公共 API snapshot、configuration metadata、安全 canary 和生命周期测试保持通过。
- [x] 发布兼容说明与 Quick Start 一键验收命令已更新。

验证入口：

```text
.\mvnw.cmd --batch-mode --no-transfer-progress -Pstarter-acceptance verify
python tools/contract-validation/validate_contracts.py
```

2026-07-22 本地结果：两个命令均 PASS，Feature 达到 Merge Ready。
