# 1.21 依赖审计 · 分组证据（2026-12-12）

本目录是 [1.21 依赖全面审计](../../42-1.21-dependency-audit.md) 的原始分组报告，保留调查时的事实、链接与置信度。总报告的结论已包含 2026-12-12 晚对 `MineRealms` / `thaumcraft-port` 组织制品的复核（总报告 §1.4）；分组报告中凡与该复核冲突之处，以总报告为准。

## 分组索引

| 文件 | 范围 | 主要产出 |
|---|---|---|
| `01-gt-core.md` | GTCEu Modern 7.5.3 及 GTCA/GTNN/GTOCore | 1.21.1 版本线、包名搬家、8.0 API 删除项 |
| `02-gt-libs.md` | LDLib / Registrate / Configuration / MixinExtras / ModularUI / KFF / Orekit | 库级 1.21 状态、Astra 36 处 LDLib 调用点 |
| `03-space-mods.md` | GCYR / Ad Astra / AssimpLoader | 当时基于 `1.21.1-0.2.4` 分支的结论，**已被总报告 §1.4 的 `multiversion` 0.2.9 复核部分推翻** |
| `04-magic-mods.md` | TC4R 及附属、Pollution、Astral Sorcery、Botania | 1.21.1 批次、Pollution 缺失、Botania 无官方版 |
| `05-libs-general.md` | Architectury / Curios / TerraBlender / Patchouli / AE2 / GuideME / Jade / JEI / KubeJS / Rhino | 版本矩阵、Forge 1.21.1 依赖图缺口、重映射 workaround 失效 |
| `06-render-shader.md` | Oculus / Embeddium / Iris / RocketFlow / AssimpLoader shader | Iris 1.21.1 可行性、`SodiumTerrainPipeline` 删除 |
| `07-platform-migration.md` | Forge 1.21 vs NeoForge 21.x、元数据、API、构建链 | 平台差异清单、ModDevGradle 迁移、`dev-mods.gradle` 不可用 |
| `08-astra-code.md` | Astra 272 个 Java、42 个 Mixin | 代码层破坏点、Mixin 目标清单、可保留/必重写 |
| `09-astra-resources.md` | 资源/数据格式 | pack_format、目录去复数、`forge:`→`c:`/`neoforge:`、资产可复用性 |
| `10-version-matrix.md` / `.json` | 29 个 MC 绑定条目的版本矩阵 | 26 个有 1.21 实现、22 个仅 NeoForge |

## 证据口径

- 各组均标注 `[官方]` / `[本地]` / `[三方]` 与置信度；未取到原始产物的写“未找到证据”，不做推断。
- `03` 组的 GCYR 结论基于 2026-12-12 之前的 `1.21.1` 分支（0.2.4）；当日晚 `multiversion` 分支完成 0.2.9 双端移植，故 GCYR 相关以总报告 §1.4、§3.3 为准。
- `05` / `10` 组关于 ModularUI “无 1.21” 的判断，已被 GCYR 1.21 的 required 依赖 `3.3.1-20261125.110835-9` 快照修正；仍无公开正式版。
