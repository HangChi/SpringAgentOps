# 发布流程

发布坐标：

- Maven：`io.springagentops`（公共仓库发布启用前仍为本地 SNAPSHOT）。
- OCI：`ghcr.io/hangchi/springagentops/app:<version>` 与
  `ghcr.io/hangchi/springagentops/console:<version>`。
- 源码与证据：GitHub Release `v<version>`。

## 本地 dry-run

```bash
python tools/release/release_dry_run.py --version 0.0.0-test --output release-dry-run
python tools/release/release_dry_run.py --verify release-dry-run
```

它生成源码 artifact、checksum、dry-run verification signature、CycloneDX SBOM、SLSA 形状的
provenance、changelog 和 release notes，不发布任何内容。`.sig` 只演练 digest 一致性；正式标签由 CI
使用 Sigstore keyless identity 签名和平台 provenance attestation。

## 正式发布

1. 确认完整测试、clean-room Quick Start、恢复演练和漏洞扫描通过。
2. 更新版本、兼容矩阵、迁移说明和 changelog，确认 tag 文档没有指向未发布契约。
3. 创建签名的 `vMAJOR.MINOR.PATCH` tag。
4. Release workflow 构建 Maven/Console、生成 SBOM/checksum、扫描镜像、推送 GHCR、keyless
   签名并生成 provenance。
5. 独立下载 release artifact，验证 checksum、签名、SBOM 和镜像 digest，再发布 release notes。

发布失败时不复用 tag；删除未公开的临时 artifact，修复后递增 prerelease 标识。已公开版本只能通过新
补丁版本修复。回滚遵循[兼容与迁移](../reference/compatibility.md)。
