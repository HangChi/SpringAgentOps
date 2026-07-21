# GitHub App Foundation Quick Start（规格预览）

用固定 secret 对官方形状 fixture 计算 HMAC，发送 installation_repositories webhook 两次，确认首次建立 inbox、第二次只返回重复成功；绑定 repository 后发送 removed，确认绑定停用。全程扫描日志 secret canary。
