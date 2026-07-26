# 十分钟 Quick Start

这条路径使用确定性的 mock Agent，不需要模型账号或付费云服务。镜像首次下载时间不计入十分钟目标。

## 前置条件

- Git 2.43+
- Docker Engine 26+，带 Compose v2
- Python 3.12+
- 至少 4 GB 可用内存和 5 GB 可用磁盘

## 启动并产生第一条 MODEL Trace

```bash
git clone https://github.com/HangChi/SpringAgentOps.git
cd SpringAgentOps
python tools/quickstart/init_env.py
docker compose up --build --detach
docker compose --profile mock run --rm mock-agent
```

最后一条命令的预期输出是 `MODEL trace verified: <32 位 trace id>`。打开
<http://127.0.0.1:8080/projects/project-alpha/traces>，列表中应出现
`quickstart-agent`。刷新页面或运行下面命令也可验证：

```bash
curl --fail --silent http://127.0.0.1:8080/api/v1/projects/project-alpha/traces
```

`.env` 由本地脚本只创建一次并被 Git 忽略；脚本不会打印密码或 Project API Key。Compose 只把 Console
绑定到 `127.0.0.1:8080`，MySQL 和后端没有 host port。local 模式固定在单一 Project，仍会把所有
模型输入和输出改为 `NOT_CAPTURED`，不得用于生产。

## 可选 Ollama 路径

这条路径会下载 `qwen2.5:0.5b`，磁盘和耗时取决于网络：

```bash
docker compose --profile ollama run --rm ollama-agent
```

预期输出同样是 `MODEL trace verified: ...`，Trace 的 provider 为 `ollama`。删除 `ollama-data`
volume 会移除已下载模型。

## 停止、重启与清理

```bash
docker compose stop
docker compose start
docker compose --profile mock run --rm mock-agent
```

重启后旧 Trace 仍在 MySQL volume 中。保留数据停止用 `docker compose down`。不可恢复地删除本地数据：

```bash
docker compose down --volumes
```

删除 `.env` 并重新运行初始化脚本可轮换所有本地凭据。

## 常见失败

- `refusing to overwrite`：已有 `.env`；保留它继续，或确认无需旧凭据后删除并重建。
- `port is already allocated`：停止占用 `127.0.0.1:8080` 的服务，或临时修改 Compose 的 host port。
- MySQL 一直 `unhealthy`：运行 `docker compose logs mysql`，通常是旧 volume 与新密码不一致；恢复旧
  `.env`，或在不需要数据时执行带 `--volumes` 的清理。
- `401 UNAUTHORIZED`：Agent 容器与 app 使用了不同 `.env`；不要手工拼接密钥，重新创建相关容器。
- `MODEL trace verified` 后页面为空：确认 URL 包含 `project-alpha` 并清除浏览器缓存。
