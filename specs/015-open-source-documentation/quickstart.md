# Open-source Documentation Feature Quick Start

用户路径的事实源是[十分钟 Quick Start](../../docs/getting-started/quickstart.md)。可执行验收由
`.github/workflows/docs.yml` 固化：

```bash
python tools/quickstart/init_env.py
docker compose up --build --detach
docker compose --profile mock run --rm mock-agent
docker compose stop
docker compose start
docker compose --profile mock run --rm mock-agent
docker compose --profile ollama run --rm ollama-agent
```

mock 与 Ollama 路径都必须输出 `MODEL trace verified: <trace-id>`。2026-07-26 的 clean-room
复核还在重启后通过 Trace Query API 查询到了重启前的 Trace，确认 MySQL volume 持久化生效。
