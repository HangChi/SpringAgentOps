# Contract Validation

该目录提供 `001-trace-event-contract` 的可重复自动校验入口。校验失败时进程返回非零状态，供本地开发和 GitHub Actions 使用。

## 本地运行

需要 Python 3.12。建议使用独立虚拟环境：

```powershell
python -m venv .venv
.\.venv\Scripts\python -m pip install --requirement tools\contract-validation\requirements.txt
.\.venv\Scripts\python tools\contract-validation\validate_contracts.py
```

Linux/macOS：

```bash
python3 -m venv .venv
.venv/bin/python -m pip install --requirement tools/contract-validation/requirements.txt
.venv/bin/python tools/contract-validation/validate_contracts.py
```

## 校验范围

- JSON Schema Draft 2020-12 metaschema、format 和有效请求示例；
- 结构负例的预期 JSON Pointer 与失败关键字；
- 时间、根 Span、重复/自引用、敏感字段与 Content/Batch 上限等语义负例；
- OpenAPI 3.1.1、外部请求 Schema 引用、规定响应集合；
- 202、207、409 响应示例；
- GitHub Actions 工作流的触发器、只读权限、固定运行时和校验命令；
- 仓库内 Markdown 本地链接。

依赖在 `requirements.txt` 中精确锁定。升级依赖时必须重新运行本校验并更新 Contract Ready 证据。
