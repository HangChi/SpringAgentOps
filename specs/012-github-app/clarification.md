# GitHub App Foundation 澄清

- Webhook endpoint 只读 raw bytes 一次；任何 JSON parse 必须在验签成功后。
- secret rotation 允许 active + previous 两个版本的短窗口，记录匹配 key version 而非 secret。
- Delivery 首次 reserve 与 inbox 同事务；重复立即返回 2xx，避免 GitHub 无意义重试。
- App 全局权限包含 Checks write 供 013；012 本身不调用 Checks API。
- v0.1 配置存平台 Project，不读取 repository 文件，因此不请求 Contents permission。
- installation token 不进入数据库；缓存 key 是 installation/repository/permission set，过期前安全刷新。
- binding 唯一范围为 GitHub host + repository node ID；rename 不改变绑定。
- GitHub.com 首发；GHES endpoint/证书/版本支持留给后续兼容 Feature。
