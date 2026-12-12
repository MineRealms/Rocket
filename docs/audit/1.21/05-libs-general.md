# 05 · 通用库 / 工具 / 查询类 mod 及传递依赖（1.21 依赖审计）

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计对象：`H:/MinecraftMods/ROCKET`（immersiveastra，Forge 1.20.1-47.4.29），28 个 JAR 见 `forge-1.20.1-47.4.29-mdk/libs/bundle.json`
- 审计日期：2026-12-12（所有"最新版本"以该日为准）
- 只做调查，未改动任何源码
- 证据等级：`[官方]`（Modrinth/CurseForge/NeoForged/Forge 官方页面、GitHub 官方仓库）、`[本地]`（直接解包 `libs/` 与下载的 1.21.1 jar 校验）、`[三方]`（镜像站/索引站/博客）
- 检索方式说明：本次 `WebFetch` 对部分站点返回 404/不可用，但 **`curl` 可用**，故大量结论直接取自 `api.modrinth.com/v2` 与 `cdn.modrinth.com` 的原始产物，并用 `unzip`/`javap` 校验。凡未拿到原始产物或官方页面的，均标注"未找到证据"。

---

## 0. 一句话结论

**NeoForge 21.1.x（MC 1.21.1）可以闭合，Forge 1.21.1 不能闭合。** 本组 15 个库中，只有 **JEI、TerraBlender、Rhino、mezz_config/mezz_config_gui** 在 1.21.1 有官方 Forge 构建；**KubeJS、Architectury、Curios、AE2、GuideME、Patchouli、Jade、REI、EMI、TOP 在 1.21.1 Forge 上均无官方构建**（Curios 仅有第三方社区移植）。同时 1.21.1 两侧都**不再需要** Astra 现有 `gradle/dev-mods.gradle` 的两处重映射 workaround：一是 AT `*()` 通配符重写（根源 Renamer 已整体不再需要），二是 JEI 内嵌 `mezz_config` 的重映射（JEI 已改为外置必需依赖）。

---

## ① 版本矩阵

> 说明：`Forge 1.21 / 1.21.1` 与 `NeoForge 1.21.1` 分列，因为二者生态在本组**分裂最严重**；`NeoForge 1.21.0` 仅在有单独产物时列出（NeoForge 官方已放弃 1.21 主线，只留 1.21.1）。

| # | mod（1.20.1 现状） | 1.21 Forge | 1.21.1 Forge | 1.21.1 NeoForge | 证据 URL | 置信度 |
|---|---|---|---|---|---|---|
| 1 | **jei** 15.74.0.234 | 19.x（同 1.21.1 产物，`game_versions=[1.21,1.21.1]`） | **19.76.1.484** | **19.76.1.484** | `https://api.modrinth.com/v2/project/jei/version?game_versions=["1.21.1"]&loaders=["forge"]`；`https://modrinth.com/mod/jei/changelog?g=1.21.1&l=neoforge` [官方] | 高 |
| 2 | **mezz_config** 0.6.10（JEI 内嵌 jarjar） | 0.7.x | **0.7.3**（独立 jar） | **0.7.3**（独立 jar） | `https://modrinth.com/mod/mezzconfig/version/zA9y1eAR`（Forge 1.21.1 0.7.1）；Modrinth API 查得 forge/neoforge 均为 0.7.3 [官方] | 高 |
| 3 | **mezz_config_gui**（可选） | 0.7.x | **mc1.21.1-0.7.1** | **mc1.21.1-0.7.1** | `https://www.curseforge.com/minecraft/mc-mods/mezzconfiggui/files/9701164`；Modrinth API `mezzconfiggui` [官方] | 高 |
| 4 | **kubejs** 2001.6.5-build.16 | — | **无** | **2101.7.2-build.381** | `https://modrinth.com/mod/kubejs/versions?page=2`（Forge 仅 `2001.6.5-build.16+forge` 1.20.1）；`https://mcreference.com/mods/kubejs-curseforge/versions`（Forge 最新仍 2001.6.5-build.26 / 1.20.1）[官方/三方] | 高 |
| 5 | **rhino** 2001.2.3-build.10 | 2101.x（多加载器 jar） | **2101.2.7-build.85**（含 Forge/Fabric/NeoForge） | **2101.2.8-build.91** | Modrinth API：forge→`2101.2.7-build.85+Rhino-1.21`、neoforge→`2101.2.8-build.91+Rhino-1.21`；`https://obmodin.com/fr-fr/modrinth/detail.php?slug=rhino`（build.85 标 Fabric/Forge/NeoForge）[官方/三方] | 高 |
| 6 | **architectury** 9.2.14 | — | **无** | **13.0.12+neoforge** | `https://modrinth.com/mod/architectury-api/versions?g=1.21.1&l=neoforge`（仅 `+neoforge`/`+fabric`，无 `+forge`）；`https://www.curseforge.com/minecraft/mc-mods/architectury-api/files/5786327`（`architectury-13.0.8-neoforge.jar`）[官方] | 高 |
| 7 | **curios** 5.14.1+1.20.1 | — | **仅第三方移植** `curios-forge-9.5.1+1.21.1`（Fitals，CurseForge 项目 1769866，非 TheIllusiveC4 官方） | **9.6.1+1.21.1** | `https://modrinth.com/mod/curios/versions`（1.21.x 全为 NeoForge）；`https://moddex.gg/mod/curios-api-forge`、`https://mineuniverse.net/mod/curios-api-forge`（移植说明）[官方/三方] | 高（官方 Forge 缺失）/ 中（移植版可用性） |
| 8 | **ae2** 15.4.10 | — | **无** | **19.2.20** | `https://appliedenergistics.org/download`（1.21.1→19.2.20；1.20.1→15.4.12）；`https://www.curseforge.com/minecraft/mc-mods/applied-energistics-2/files/all`（1.21.1 仅 `[NEOFORGE]`，Forge 止于 15.4.x/1.20.1）[官方] | 高 |
| 9 | **guideme** 20.1.14 | — | **无** | **21.1.22** | `https://modrinth.com/mod/guideme/version/21.1.21`、`https://modcraft.tv/version.php?id=guideme&version=MfzKuNeT`（21.1.0 起改用 NeoForge 版本号方案）；Modrinth API neoforge→21.1.22 [官方/三方] | 高 |
| 10 | **TerraBlender** 3.0.1.10 | **4.0.0.0**（forge）/ **4.0.0.0**（neoforge） | **4.1.0.8** | **4.1.0.8** | `https://modrinth.com/mod/terrablender/version/b3ecJhTw`（4.0.0.0 Forge 1.21）；`https://www.curseforge.com/minecraft/mc-mods/terrablender/files?gameVersionTypeId=1`（`TerraBlender-forge-1.21.1-4.1.0.8`，并一路到 `1.21.11-21.11.0.0`）；`https://www.curseforge.com/minecraft/mc-mods/terrablender-neoforge/files/6054947`（neo 4.1.0.8）[官方] + [本地] 两 jar 均解包核实 | 高 |
| 11 | **Patchouli** 85-FORGE | 1.21-89-**NEOFORGE** | **无** | **1.21.1-93-neoforge** | `https://www.curseforge.com/minecraft/mc-mods/Patchouli`（主线 1.20.1-85-FORGE；1.21/1.21.1 均 NEOFORGE）；`https://modrinth.com/mod/patchouli/version/1.21.1-93-neoforge` [官方] | 高 |
| 12 | **Jade** 11.13.3+forge | — | **无** | **15.11.0+neoforge**（15.10.6 亦为 1.21.1 稳定版） | `https://modrinth.com/mod/jade/version/15.10.5+neoforge`；`https://www.mcmod.cn/class/3482.html`（Forge 只列到 1.20.4）；Modrinth API forge→NONE [官方/三方] | 高 |
| 13 | **REI**（可选） | — | **无** | **16.0.799+neoforge** | `http://modrinth.com/mod/rei/version/b8gfS9Je`（依赖 Architectury + Cloth Config）；`https://modrinth.com/mod/curios/…` 的 Forge 移植说明亦称"REI/EMI 无 1.21.1 Forge 构建" [官方] | 高 |
| 14 | **EMI**（可选） | — | **无** | **1.1.24+1.21.1+neoforge** | `https://modrinth.com/mod/emi/version/UwFjsK2A`（1.1.20）；Modrinth API neoforge→1.1.24；forge→NONE [官方] | 高 |
| 15 | **TOP / theoneprobe**（可选） | — | **无** | **1.21_neo-12.0.10** | `http://www.modrinth.com/mod/the-one-probe/versions`（`1.21.1-12.0.10-fabric` / `1.21_neo-12.0.10`；Forge 最新 `1.20.1-10.0.6`）[官方] | 高 |

### 1.1 附：本组新出现的传递依赖（1.20.1 侧不存在）

| 依赖 | 1.21.1 版本 | 谁需要 | 备注 |
|---|---|---|---|
| **better-advanced-tooltips**（BAT） | 2101.1.0-build.5 | KubeJS 2101 | KubeJS 已把它 jar-in-jar 内嵌（`META-INF/jarjar/better-advanced-tooltips-2101.1.0-build.1.jar`），声明为 *optional*；[本地] 解包 `kubejs-neoforge-2101.7.2-build.381.jar` 核实 |
| **Cloth Config** | 15.0.140+neoforge | REI 16.x | REI 16 的 required 依赖，bundle 中没有，需要新增（Astra 1.20.1 侧无此项，因未装 REI） |

### 1.2 关键版本区间（[本地] 解包 1.21.1 正式产物读取元数据）

**KubeJS 2101.7.2-build.381（`META-INF/neoforge.mods.toml`）**
```
neoforge      required  [21.1.199,)
rhino         required  [2101.2.7-build.81,)
jei           optional  [19.25.0.322,)
roughlyenoughitems optional [16.0.799,)
emi           optional  [1.1.22,)
betteradvancedtooltips optional [2101.1.0-build.1,)
```
→ **不再声明 architectury**（1.20.1 的 2001.6.5 是 `architectury [9.1.12,) required`，[本地] `libs/kubejs-forge-2001.6.5-build.16.jar`）。
→ `neoforge [21.1.199,)` 说明 **KubeJS 2101 实际只支持 1.21.1（21.1.x）**，尽管 Modrinth 页面把 `1.21` 也列进 game_versions。

**JEI 19.76.1.484（`META-INF/mods.toml`，Forge 版）**
```
loaderVersion="[51,)"
mezz_config      mandatory=true  [0.6.10,1.0.0)
mezz_config_gui  mandatory=false [0.7.1,0.8)
forge            mandatory=true  [51.0.31,)
minecraft        mandatory=true  [1.21, 1.21.1)
```
→ 与 1.20.1 的 15.74.0.234 完全一致的 `mezz_config [0.6.10,1.0.0)`（区间未随大版本变动）。
→ ⚠️ **坑**：Forge 1.21.1 产物的 `minecraft` 区间写作 `[1.21, 1.21.1)`，对字面 1.21.1 是否匹配未验证（同一 jar 被 Modrinth 同时标注 1.21 与 1.21.1）；仅记录现象，未找到官方解释。

**TerraBlender 4.1.0.8**
```
forge 版：loaderVersion="[48,)" ; forge [48.0.24,)
neoforge 版：loaderVersion="[1,)" ; neoforge [20.4,)
```

---

## ② 破坏性 API / 配置差异

### 2.1 主版本跳跃总览（全部为大版本断裂，无一可"直接换 jar"）

| 库 | 1.20.1 → 1.21.1 | 破坏性质 |
|---|---|---|
| JEI | **15 → 19**（+4 个主版本） | 插件 API 全面重构；配方改为 Codec/Registry 化；`mezz_config` 由内嵌改为外置必需 |
| KubeJS | **2001.6.5 → 2101.7.2** | 脚本 API/事件/绑定层重写；加载器从 Forge 改为 NeoForge；依赖集合变化（去 Architectury、加 BAT） |
| Rhino | **2001.2.3 → 2101.2.8** | 随 KubeJS 配套跳跃，脚本绑定命名空间变化 |
| Architectury | **9 → 13** | 包名/平台层从 `net.minecraftforge` 迁到 `net.neoforged`；**Forge 平台产物消失** |
| Curios | **5.14.1 → 9.6.1** | 槽位/数据包条件、能力系统（1.20.3 Capability 重做）全改；1.21 起 Forge 上游停更 |
| AE2 | **15.4.10 → 19.2.20** | 内置指南书抽离为 GuideME 强依赖；Capability/网络/注册表全量迁移到 NeoForge API |
| GuideME | **20.1.14 → 21.1.22** | 版本号方案改为 NeoForge 式；渲染层（Sodium 兼容、场景缓存）变化 |
| TerraBlender | **3.0.1.10 → 4.1.0.8**（后续 5/6/21.x） | 生物群系注入 API 调整；但 **AT 通配符写法原样保留** |
| Patchouli | **85 → 93** | Forge 线终止；书页/多重结构 JSON 有变更 |
| Jade | **11.13.3 → 15.11.0** | 提供器 API（`IWailaPlugin`→`IWailaClientRegistration`）与 StreamCodec 化 |
| REI / EMI / TOP | 16.0.799 / 1.1.24 / 12.0.10 | 均为 NeoForge-only；REI 新增 Cloth Config 依赖 |

### 2.2 加载器侧的根本差异（决定选边）

1. **Forge 1.21.1 已全面 MojMaps（无 SRG 运行时）**
   - [本地] 解包 `TerraBlender-forge-1.21.1-4.1.0.8.jar` 与 `jei-1.21.1-forge-19.76.1.484.jar`：**0 个** `m_[0-9]{4,}_` 形态标识符，jar 内**无 refmap**（`terrablender.mixins.json` 仍声明 `"refmap": "terrablender.refmap.json"` 但该文件不存在）。
   - [本地] JEI 1.21.1 Forge 的 `META-INF/accesstransformer.cfg` 使用**官方字段名**（如 `public net.minecraft.client.gui.screens.recipebook.RecipeBookComponent width`），而非 1.20.1 时代的 SRG `f_xxxxx_`。
   - [三方] 中文技术总结：「Forge 在 1.20.6 在生产环境下也全面转向了 MojMaps」`https://www.mcbbs.co/thread-4101-1-1.html`
   - ⚠️ **文档与事实冲突**：Forge 官方 1.21.x AT 文档仍写「When using Access Transformers on Minecraft classes, the SRG name must be used for fields and methods」，示例仍是 `f_129758_` / `m_137477_`：`https://docs.minecraftforge.net/en/1.21.x/advanced/accesstransformers/` [官方]。判定：**该页为 1.20.4 及以前内容的未更新残留**（与 1.21.1 实际产物直接矛盾），以产物为准；这一点建议在迁移评审中单独确认。
2. **NeoForge 21.1.x**：MojMaps、`neoforge.mods.toml`、`[[accessTransformers]]`、`[[mixins]]`、`type="required"/"optional"`、能力/网络/注册表全部走 `net.neoforged.*`（详见同组报告 `07-platform-migration.md`）。
3. **本组最尖锐的分裂**：`KubeJS / Architectury / Curios / AE2 / GuideME / Patchouli / Jade / REI / EMI / TOP` 十个库的 1.21 更新线**只发 NeoForge**；1.21.1 Forge 能拿到的只有 `JEI / TerraBlender / Rhino / mezz_config(+gui)` 四个。

### 2.3 具体配置面差异（迁移会踩到的点）

- **JEI + mezz_config**：1.20.1 时代 `mezz_config` 由 JEI 以 JarJar 内嵌（[本地] `libs/jei-1.20.1-forge-15.74.0.234.jar` 含 `META-INF/jarjar/mezz_config-1.20.1-forge-0.6.10.jar`）；1.21.1 产物**不含任何 `META-INF/jarjar/`**（[本地] `unzip -l jei-1.21.1-forge-19.76.1.484.jar` 仅有 `mezz/jei/modshade/...`）。官方原因见 `https://github.com/mezz/JustEnoughItems/issues/4637`：mezz 明确停止 bundling，因为「NeoForge 会优先使用 mods 文件夹里的版本，即使它过旧并导致崩溃」[官方 issue]。
  - 后果：**bundle 必须新增独立 `mezz_config`（0.7.3）条目**，且客户端如需配置 UI 还要 `mezz_config_gui`（0.7.1）。`https://github.com/mezz/JustEnoughItems/issues/4631` 记录了"只装 JEI 报 `Mod jei requires mezz_config 0.6.10 or above`"、以及 `mezz_config_gui` 被标 optional 但实际必需（已在 19.71.0.471 修）。
- **KubeJS 2101**：`loaderVersion="[2,)"`（javafml 2，Forge 侧为 1）+ `neoforge [21.1.199,)`；脚本层 `StartupEvents/ServerEvents/ClientEvents` 结构沿用但大量事件签名与 `ItemEvents`/`RecipeEvents` 细节变化；`architectury` 依赖被移除、BAT 变为可选内嵌。
- **Curios 9.x**：1.20.3 能力重做后，`ICurioItem`/`ICurio` 接口、`SlotProvider`、`curios:slot` 数据包条件（`forge:condition` → NeoForge `neoforge:conditions`）都有变动；第三方 Forge 移植版说明里明确：「Datapack slot conditions accept both `forge:condition` and `neoforge:conditions`」「Access transformers use SRG names, as required by Forge」`https://moddex.gg/mod/curios-api-forge` [三方]（该句对 Forge 1.21.1 的 SRG 描述与 `2.2 产物证据冲突，移植版可能沿用了 1.20.x 写法，需实测）。
- **AE2 19.x**：指南书彻底外置为 GuideME（`https://modrinth.com/mod/ae2/version/XirZ0Ibs`："The AE2 guidebook has been extracted into its own mod (GuideME), which is now a required dependency"），`appeng.api.*` 的 Grid/能量/存储接口在 Capability 重做后签名变动。
- **TerraBlender 4.x**：`Region`/`BiomeSelectionContext` 等注入 API 与 3.x 不兼容；但 jar 内 **AT 仍是同样的 5 条 `*()` 通配符**（见 `3）。

---

## ③ `gradle/dev-mods.gradle` 的重映射 workaround 在 1.21 是否仍适用

Astra 现有 workaround 共三块（`forge-1.20.1-47.4.29-mdk/gradle/dev-mods.gradle`）：

### 3.1 `rewriteWildcardAccess`（TerraBlender AT `*()` 通配符重写，第 7–31、84–91、114–123 行）

**现状机制**：注释写「Renamer 2.2.3 sends Forge's wildcard method descriptor `*()` through ASM」，故在把 jar 交给 Renamer 前把 ` *()` 临时补成 ` *()V`，重映射后再还原。

**1.21.1 结论：整体不再需要（两侧皆然）。**

| 维度 | 结论 | 证据 |
|---|---|---|
| 通配符本身是否仍合法 | **仍合法**。TerraBlender 4.1.0.8 的 Forge 版与 NeoForge 版 jar 中均仍有 5 条 `*()`：`Climate$RTree$Node/Leaf/SubTree`、`OverworldBiomeBuilder`、`SurfaceRules$Context` | [本地] `unzip -p TerraBlender-{forge,neoforge}-1.21.1-4.1.0.8.jar META-INF/accesstransformer.cfg | grep -c '\*()'` = 5 / 5；FML AT 规范 `https://github.com/MinecraftForge/AccessTransformers/blob/master/FMLAT.md` [官方] |
| NeoForge 21.1.x 是否仍支持 `*()` | **是**（其官方 NeoForge 产物自己就带 `*()`，若解析器不支持则 mod 自身启动即失败） | 同上 [本地] |
| 1.21.2+ 的 AT 解析器重写风险 | 不影响 1.21.1（ANTLR 移除发生在 1.21.2/1.21.3） | `https://neoforged.net/news/2024-retrospective/` [官方]，亦见 `07-platform-migration.md:59` |
| 为什么不再需要重写 | 触发条件是 **Renamer 2.2.3 的 ASM 解析缺陷**。1.21.1 两侧都**不再有 SRG→named 的重映射环节**：NeoForge 用 ModDevGradle（无 Renamer 等价物），Forge 1.21.1 已是 MojMaps 运行时（`2.2 产物证据）→ 没有 Renamer，就没有 `*()` 过 ASM 的机会 | [本地] + [三方] |
| 若强行在 Forge 1.21.1 保留 Renamer/FG7 | **未找到证据**表明 Renamer 现版本（plugin 1.0.1 / README 示例 1.0.17，`https://plugins.gradle.org/plugin/net.minecraftforge.renamer/1.0.1`、`http://onlybits.org/MinecraftForge/renamer`）已修复 `*()` 解析。不建议走这条路 | 未找到证据 |

### 3.2 JEI 内嵌 `mezz_config` 重映射（`extractDevJeiConfig` / `jeiConfig` / `replaceEmbeddedJars`，第 92–111、132–141 行）

**现状机制**：把 JEI jar 里的 `META-INF/jarjar/mezz_config-*.jar` 抽出来单独交给 Renamer，再塞回去（因为 Renamer 默认只遍历外层 archive）。

**1.21.1 结论：workaround 失效且必须删除。**
- JEI 19.76.1.484（Forge 与 NeoForge 同版本号）**不再内嵌 mezz_config**：`unzip -l` 无 `META-INF/jarjar/mezz_config-*`，只有 `mezz/jei/modshade/*`（lucene 等 shading）[本地]。
- `mezz_config` 改为独立 mod（0.7.3，Forge/NeoForge/Fabric 均有），由启动器当作普通 mod 加载 [官方 `https://github.com/mezz/JustEnoughItems/issues/4637`、Modrinth API]。
- 因此 1.21 迁移时：**删掉 `extractDevJeiConfig` 整段逻辑**，`libs/bundle.json` 新增 `mezz_config`（+ 可选 `mezz_config_gui`），并在 `dev-mods.gradle` 里按普通 artifact 走（无需特殊处理，因为也已经没有 Renamer 了）。
- 附带变化：JEI 的可选依赖 `mezz_config_gui` 区间从 1.20.1 的 `[0.5.10,)` 收紧为 1.21.1 的 `[0.7.1,0.8)` [本地 `mods.toml`]。

### 3.3 refmap / `srg-to-named` 相关（`refmapMappings`、`mixin.env.remapRefMap`、`--mixin` 参数，第 184–196 行）

**1.21.1 结论：不再适用。**
- 1.21.1 的库产物**不再携带 refmap**（[本地] TerraBlender Forge 1.21.1 内只有 `terrablender.mixins.json`，无 `terrablender.refmap.json`），`mixin.env.refMapRemappingFile` 指向一个已无意义的 srg 映射。
- NeoForge 侧 Mixin 声明改为 `neoforge.mods.toml` 的 `[[mixins]]`（`https://neoforged.net/news/20.3release/` [官方]），不再需要 `--mixin` 命令行注入（该注入原本是为了"目录形态的开发 mod 拿不到 jar manifest 的 `MixinConfigs`"）。
- 例外：**Astra 自身**在 1.21.1 若继续用 mixin，仍需自己的 refmap 或 `mixin.env` 配置，但那是"自己的 mixin"问题，不是依赖重映射问题。

### 3.4 仍会保留的部分

- GTCEu 的内嵌库替换（`replaceEmbeddedJars` + `devBundleEmbedded`：Registrate / ldlib）在 1.21.1 大概率仍需同类机制，**但那是 GTCEu 1.21 是否存在的问题，属第 3/4 组范围**；本组不裁决。
- `bundleStatus`（SHA-256 校验）、`devBundle*` 配置划分（compile/runtime/client/shader）与 1.21 无关，可原样保留。

---

## ④ 依赖图能否闭合

### 4.1 NeoForge 21.1.x（MC 1.21.1）—— **可以闭合** ✅

| 边 | 声明区间 | 可得版本 | 结论 |
|---|---|---|---|
| kubejs 2101.7.2-build.381 → neoforge | `[21.1.199,)` | NeoForge 21.1.268（见 `07-platform-migration.md:33`） | ✅ |
| kubejs → rhino | `[2101.2.7-build.81,)` | 2101.2.8-build.91 | ✅ |
| kubejs → betteradvancedtooltips | `[2101.1.0-build.1,)` optional，已内嵌 | 内嵌 2101.1.0-build.1 | ✅ |
| kubejs → jei | `[19.25.0.322,)` optional | 19.76.1.484 | ✅ |
| kubejs → rei | `[16.0.799,)` optional | 16.0.799+neoforge（恰好等于下限） | ⚠️ 紧贴下限，REI 后续版本需同步 |
| kubejs → emi | `[1.1.22,)` optional | 1.1.24 | ✅ |
| jei → mezz_config | `[0.6.10,1.0.0)` required | 0.7.3（**需新增到 bundle**） | ✅ 但需补条目 |
| jei → mezz_config_gui | `[0.7.1,0.8)` optional | mc1.21.1-0.7.1 | ✅ |
| ae2 19.2.20 → guideme | required（页面表述为"Any compatible version"） | 21.1.22 | ✅（区间未逐字核实：AE2 jar 7.8 MB 未下载成功） |
| rei → architectury | required | 13.0.12+neoforge | ✅ |
| rei → cloth-config | required | 15.0.140+neoforge | ⚠️ **新依赖，bundle 中不存在** |
| terrablender / patchouli / curios / jade / top | 无进一步硬依赖 | — | ✅ |
| **architectury 13.x** | 无 | — | ✅（且 KubeJS 2101 已不再需要它，属可选） |

结论：**NeoForge 21.1.x 闭合，需新增 3 个条目：`mezz_config`、`mezz_config_gui`(可选)、`cloth-config`(仅当装 REI)**。

### 4.2 Forge 1.21.1 —— **不能闭合** ❌

缺口（无官方 1.21.1 Forge 构建）：
1. **KubeJS**（无 Forge 线；Rhino 虽有 Forge 版本，但 KubeJS 本体没有 → 脚本层整体缺失）
2. **Architectury 13.x**（无 `+forge`）
3. **AE2 19.x**（Forge 止于 15.4.x / 1.20.1）
4. **GuideME 21.1.x**（无 Forge）
5. **Patchouli**（1.21 起只有 NEOFORGE）
6. **Jade 15.x**（Forge 止于 1.20.4）
7. **REI / EMI / TOP**（均 NeoForge/Fabric only）
8. **Curios**（上游无，仅第三方移植 `curios-forge-9.5.1+1.21.1`，非官方、无 EMI/REI 集成）

仍可得的：**JEI 19.76.1.484(Forge)、TerraBlender 4.1.0.8(Forge)、Rhino 2101.2.7-build.85、mezz_config 0.7.3(Forge)、mezz_config_gui 0.7.1(Forge)**。

即：Forge 1.21.1 路线等于 **"没有 KubeJS、没有 AE2、没有 Patchouli/Jade"**，对以 Botania/TC4R/AE2/KubeJS 为内容骨架的整合包是**结构性缺失**，不是配置能补的。

### 4.3 与 1.21（21.0.x）的差别

- 多数库的产物 `game_versions=[1.21, 1.21.1]`（JEI、Architectury 13.0.12、Curios 9.6.1、TerraBlender 4.x、REI 16.0.799、EMI）；
- **KubeJS 2101 例外**：`neoforge [21.1.199,)` → 只能跑 21.1.x；
- 但 NeoForge 官方已"立即放弃 1.21 支持、首发 1.21.1"（`https://neoforged.net/news/2024-retrospection/`），故**目标应锁定 1.21.1 / NeoForge 21.1.x**，1.21（21.0.x）不作为目标。

---

## ⑤ 未找到证据 / 需后续核实

1. `net.minecraftforge.renamer` 现版本是否已修复 AT `*()` 的 ASM 解析问题 —— **未找到证据**（Gradle Plugin Portal 仅列 1.0.1，GitHub README 示例 1.0.17，无 changelog 提到 wildcard）。
2. Forge 官方 1.21.x AT 文档仍要求 SRG 名，与 1.21.1 产物（官方名、无 refmap、无 `m_`）矛盾 —— 官方页面**未给出 1.21.1 的更正说明**，本报告以产物为准。
3. AE2 19.2.20 → GuideME 的**精确** `versionRange` —— 未逐字核实（AE2 jar 7.8 MB 下载超时）。已用 Modrinth 依赖 API 确认 19.2.20 的**唯一外部 required 依赖就是 `guideme`**（另有 optional `wthit`/`emi`、一个 incompatible 项）；页面仅显示"Any compatible version"。
4. JEI 1.21.1 Forge 的 `minecraft` 区间 `[1.21, 1.21.1)` 与 1.21.1 实际启动是否冲突 —— 仅记录现象，**未找到官方解释**。
5. `curios-forge-9.5.1+1.21.1`（第三方 Fitals 移植）的实际可用性/稳定性 —— 仅见发布页，**无独立测试证据**。
6. Curios 9.5.1 Forge 移植页称"AT 使用 SRG 名（Forge 要求）"与 `2.2 产物结论冲突 —— 未找到权威裁决，需在 1.21.1 Forge POC 中实测。

---

## ⑥ 本报告使用的本地校验命令（可复现）

```bash
# 1.20.1 侧：JEI 内嵌 mezz_config、TerraBlender AT 通配符
unzip -l libs/jei-1.20.1-forge-15.74.0.234.jar | grep jarjar
unzip -p libs/TerraBlender-forge-1.20.1-3.0.1.10.jar META-INF/accesstransformer.cfg | grep -c '\*()'

# 1.21.1 侧（产物自 cdn.modrinth.com 下载后）
unzip -l jei-1.21.1-forge-19.76.1.484.jar | grep -i jarjar          # → 无 mezz_config
unzip -p jei-1.21.1-forge-19.76.1.484.jar META-INF/accesstransformer.cfg | head
unzip -p TerraBlender-forge-1.21.1-4.1.0.8.jar META-INF/accesstransformer.cfg | grep -c '\*()'   # → 5
grep -rl "m_[0-9]\{4,\}_" <unzipped-dir> --include="*.class" | wc -l                            # → 0（无 SRG）
```

---

## ⑦ 结论摘要（给决策者）

1. **选边：NeoForge 21.1.x / MC 1.21.1**。Forge 1.21.1 在本组直接缺 8–10 个库（KubeJS、AE2、GuideME、Patchouli、Jade、Architectury、REI/EMI/TOP），无补救路径。
2. **Astra 的两处重映射 workaround 在 1.21.1 全部作废**：TerraBlender `*()` 重写（无 Renamer 环节）、JEI `mezz_config` 内嵌重映射（已外置）。`dev-mods.gradle` 应整体重写为 ModDevGradle + `neoforge.mods.toml`。
3. **AT `*()` 通配符本身在 1.21.1 仍合法**（NeoForge 4.1.0.8 官方 jar 自带 5 条），所以 "Astra 需要用通配符绕过 TerraBlender AT" 这个二手结论在 1.21.1 **不再成立**。
4. **依赖图（NeoForge）闭合**，但需新增 `mezz_config`、`mezz_config_gui`、`cloth-config` 三个 bundle 条目；REI 16.0.799 紧贴 KubeJS 下限，升级需联动。
