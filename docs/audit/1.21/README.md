# 1.21 依赖审计 · 分组证据（2026-12-12）

最新结果见[核心玩法联测](17-logistics.md)和[统一分支合并记录](16-unified.md)。旧报告的功能覆盖率只适用于各自当时的分支。

Rocket 本体已建立 [Stonecutter 双版本工程](../../../multiversion/README.md)，见[第二阶段验证记录](15-rocket.md)和[第一阶段历史记录](14-rocket.md)。

优先阅读[开发服复核](11-runtime-check.md)、[版本矩阵](10-version-matrix.md)与[总报告](../../42-1.21-dependency-audit.md)。01 至 09 保留初次调查过程，部分结论已被发布包和联测结果修正。

## 分组索引


| 文件 | 范围 | 主要产出 |
|---|---|---|
| `01-gt-core.md` | GTCEu Modern 7.5.3 及 GTCA/GTNN/GTOCore | 1.21.1 版本线、包名搬家、8.0 API 删除项 |
| `02-gt-libs.md` | LDLib / Registrate / Configuration / MixinExtras / ModularUI / KFF / Orekit | 库级 1.21 状态、Astra 36 处 LDLib 调用点 |
| `03-space-mods.md` | GCYR / Ad Astra / AssimpLoader | 当时基于 `1.21.1-0.2.4` 分支的结论，**已被总报告 `1.4 的 `multiversion` 0.2.9 复核部分推翻** |
| `04-magic-mods.md` | TC4R 及附属、Pollution、Astral Sorcery、Botania | 1.21.1 批次、Pollution 缺失、Botania 无官方版 |
| `05-libs-general.md` | Architectury / Curios / TerraBlender / Patchouli / AE2 / GuideME / Jade / JEI / KubeJS / Rhino | 版本矩阵、Forge 1.21.1 依赖图缺口、重映射 workaround 失效 |
| `06-render-shader.md` | Oculus / Embeddium / Iris / RocketFlow / AssimpLoader shader | Iris 1.21.1 可行性、`SodiumTerrainPipeline` 删除 |
| `07-platform-migration.md` | Forge 1.21 vs NeoForge 21.x、元数据、API、构建链 | 平台差异清单、ModDevGradle 迁移、`dev-mods.gradle` 不可用 |
| `08-astra-code.md` | Astra 272 个 Java、42 个 Mixin | 代码层破坏点、Mixin 目标清单、可保留/必重写 |
| `09-astra-resources.md` | 资源/数据格式 | pack_format、目录去复数、`forge:`→`c:`/`neoforge:`、资产可复用性 |
| [10-version-matrix](10-version-matrix.md) | 36 条依赖记录 | [机器可读清单](10-version-matrix.json) |
| [11-runtime-check](11-runtime-check.md) | NeoForge 1.21.1 联测 | [补充包锁文件](neoforge-1.21.1.lock.json) |
| [12-pollution](12-pollution.md) | Pollution 必需及可选前置 | 源码核对及神秘能源独立试载 |
| [13-local-ports](13-local-ports.md) | 后续本地移植 | 1.21.1 专服扩展组合与验证范围 |
