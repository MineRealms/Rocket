# Minecraft 1.21.1 依赖与移植记录

最新文明附属移植、旧存档兼容和续修结果见[文明附属验收](18-civilization-parity.md)。货运与工作流见[核心玩法联测](17-logistics.md)和[统一分支合并记录](16-unified.md)。旧报告的功能覆盖率只适用于各自当时的分支。

Rocket 本体已建立 [Stonecutter 双版本工程](../../../neoforge/README.md)，见[第二阶段验证记录](15-rocket.md)和[第一阶段历史记录](14-rocket.md)。

优先阅读[开发服复核](11-runtime-check.md)、[版本矩阵](10-version-matrix.md)与[早期差异报告](../../archive/42-1.21-dependency-audit.md)。初期依赖调查已压缩为[摘要](01-initial-dependency-findings.md)；平台、代码和资源迁移清单仍保留供实现时查阅，初查结论不得覆盖后续锁定和联测证据。

## 分组索引


| 文件 | 范围 | 主要产出 |
|---|---|---|
| [01-initial-dependency-findings](01-initial-dependency-findings.md) | 01–06 初期依赖调查 | 保留 API 迁移风险、平台依赖边界及候选方案；当前版本和验证状态见 10–13 |
| `07-platform-migration.md` | Forge 1.21 vs NeoForge 21.x、元数据、API、构建链 | 平台差异清单、ModDevGradle 迁移、`dev-mods.gradle` 不可用 |
| `08-astra-code.md` | Astra 272 个 Java、42 个 Mixin | 代码层破坏点、Mixin 目标清单、可保留/必重写 |
| `09-astra-resources.md` | 资源/数据格式 | pack_format、目录去复数、`forge:`→`c:`/`neoforge:`、资产可复用性 |
| [10-version-matrix](10-version-matrix.md) | 36 条依赖记录 | [机器可读清单](10-version-matrix.json) |
| [11-runtime-check](11-runtime-check.md) | NeoForge 1.21.1 联测 | [补充包锁文件](neoforge-1.21.1.lock.json) |
| [12-pollution](12-pollution.md) | Pollution 必需及可选前置 | 源码核对及神秘能源独立试载 |
| [13-local-ports](13-local-ports.md) | 后续本地移植 | 1.21.1 专服扩展组合与验证范围 |
