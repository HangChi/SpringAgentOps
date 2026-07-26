# GitHub App Foundation Readiness

Specification、Architecture、Contract 与 Implementation 已完成；MySQL、WireMock、HTTP
边界、HMAC 官方向量、并发去重和恢复测试均已通过。

- [x] 最小权限、验签、Delivery、绑定、secret/token 生命周期明确。
- [x] 012 foundation 与 013 PR 编排分离。
- [x] OQ-012、四 Gate 与 permission manifest 已按实现授权收敛。
- [x] OpenAPI、JSON Schema、App manifest 与四类官方形状 fixture 可机器读取。
- [x] Delivery 保留不少于 30 天，token 仅内存缓存，secret/private key 由外部 port 提供。
