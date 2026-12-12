# 04 魔法链依赖审计：TC4R / Pollution / Astral Sorcery / Botania（Forge 1.20.1 → 1.21 系列）

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计日期：2026-12-12
- 范围：TC4R（含 forbidden_magic / tainted_magic / thaumictinkerer / thaumicenergistics）、Pollution（MineRealms 移植）、Astral Sorcery（MineRealms 1.20.1 fork）、Botania，以及它们的强制/可选传递依赖（Curios、TerraBlender、Patchouli），并回答「Astra 魔法推进与 HV 路线在 1.21 是否还成立」。
- 只做调查，未修改项目源码；未安装、未启动任何 1.21 实例。
- 目标平台口径沿用 [07 号平台审计](07-platform-migration.md)：**1.21.1 + NeoForge 21.1.x 为主目标**；Forge 1.21.1 作为次选。

### 取证说明与限制

- `WebSearch` 可用；`WebFetch` **部分可用**：GitHub 仓库/raw 文件、Modrinth API 抓取成功，个别请求报
  `WebFetch local fallback disabled (CODEBUDDY_WEBFETCH_DISABLE_LOCAL_FALLBACK=1)`（Modrinth `astral-sorcery` 版本列表），已改用镜像站与 MC 百科数据，并注明来源等级。
- CurseForge 页面正文未直接抓取（仅取 WebSearch 摘要）；Modrinth / GitHub / MC 百科 / maven 目录为直接抓取。
- 证据等级：`[官方]`=原作者/官方仓库与官方 maven、官方发布页；`[索引]`=Modrinth/CurseForge/MC 百科/maven 目录/第三方镜像；`[本地]`=工作区源码与 JAR。
- 版本号与日期以抓取当日页面为准；未抓到的细节一律写「未找到证据」。

---

## ① 结论速览

| 模组（当前 1.20.1 版本） | 1.21 同等实现 | 内容缺失（相对 1.20.1） | API / 前置差异 | 置信度 |
|---|---|---|---|---|
| **thaumcraft** 4.2.3.5-1.20.1-port.0.1.0-20772（TC4R） | **官方 1.21.1 NeoForge**：同一项目 `thaumcraft-port/thaumcraft-4r` 每个构建号同时发布 `1.20.1-forge-<build>.zip` 与 `1.21.1-neoforge-<build>.zip`，最新 20795（2026-12-08） | 未见核心内容删减的证据；1.21.1 运行包内含 thaumcraft / forbidden_magic / tainted_magic / thaumictinkerer / warptheory / nodalmechanics / thaumicbases | Curios `5.14.1+1.20.1` → `9.5.1+1.21.1`（9.x 移除 1.20.x 兼容层）；TerraBlender `3.0.1.10–3.0.1.11` → `4.1.0.8`（1.21.1 唯一可用且停留在 2025-01 beta）；JEI 15.x→19.x、Jade 11.13→15.10、KubeJS 2001.6→2101.7；JAR 仍为二进制发行、**All Rights Reserved** | 高（版本/日期）／中（内部 `dev.tc4port` API 是否同名，需 dev zip 核对） |
| **forbidden_magic** 0.574-…-20766 | 官方 1.21.1：`0.574-1.21.1-port.0.1.0-20759`（正式通道） | 可选联动（thaumictinkerer / botania / bloodmagic→NeoVitae / twilightforest / mna）中 **Botania 1.21.1 无官方发行**、**Mana and Artifice 只有 1.20.1** | 依赖同 TC4R；Blood Magic → **NeoVitae 1.1.34–1.1.48** 替代 | 高 |
| **tainted_magic** 8.1.1-…-20769 | 官方 1.21.1：`8.1.1-1.21.1-port.0.1.0-20759` | 未找到内容差异证据 | 无独占前置 | 高 |
| **thaumictinkerer** 2.5-…-20772 | 官方 1.21.1：`2.5-1.21.1-port.0.1.0-20759` | 依赖 Botania / AE2 / CC:T 的联动在 1.21.1 受上游发行状态限制 | AE2 `19.2.17–19.2.18` + GuideME ≥21.1.1；CC:T 1.120.2（上游 Alpha） | 中高 |
| **thaumicenergistics**（旧 20711，未入 bundle） | **社区移植 1.21.1**：TC4R 附属索引列出 `2.4.17-alpha`（文件 `2.4.18-alpha`） | 未找到功能差异证据；alpha 通道 | AE2 19.2.x | 中 |
| **pollution** 1.0.0-1.20.1-port.0.1.0（e2a6b8b） | **完全无**：无 1.21 官方或社区移植。仓库只有 `master`（2026-11-17），TC4R 附属索引把 Pollution 标为「仅 1.20.1」 | 全部：污染/咒波系统、魔法多方块、光井代理、AE2 联动、`pollution:alfheim` 维度与矿脉、魔力流体 | 无 1.21 构件可谈 API；且其硬前置 GTCEu 在 1.21.1 只有 7.0.2/8.0-snap（7.0.0 起注册与配方 API 重写） | 高 |
| **astralsorcery** 1.20.1.0（MineRealms fork，869ce1c） | **官方 1.21.1 NeoForge 2.0.x**（原作者 HellFirePvP，默认分支即 `1.21.1`，`mod_version=2.0.3`） | 1.20.1 fork 是「把老 AS 拖到 1.20.1」；官方 2.0.x 是重写线，**逐项玩法差异未找到完整对照证据** | NeoForge `21.1.252`、`curios 9.5.1+`、**新增硬前置 observerlib 1.10.3.31 与 gander 0.2.31**；`RegistryObject`→`DeferredHolder`、`ForgeRegistries`→`BuiltInRegistries`/`NeoForgeRegistries` | 高（存在性）／中（内容对齐度） |
| **botania** 1.20.1-456-FORGE | **官方无 1.21.x 发行版**（Modrinth 最新仍为 `1.20.1-456-forge`，2026-09-17；官方 maven 仅 `botania-neoforge-1.21.1` 的 `448–457-SNAPSHOT`，最新 2026-10-11 为非发布构件）；**社区非官方：Botania Revived**（NeoForge 1.21.1，`3.0.1`，2026-12-11） | Revived 保留 mana/功能花/符文祭坛/精灵交易/Lexica 等主线，并新增 Wither Mana Rose；**Alfheim 与具体花种的逐项差异未找到证据** | 官方 1.20.1 需 Patchouli（≥1.20.1-83）；Revived 需 NeoForge `21.1.240+`、Patchouli `1.21.1-93`；包名/内部实现不同，**按官方 Botania 编译的附属不保证兼容** | 高（官方无发行）／中（Revived 内容） |
| curios 5.14.1+1.20.1 | 官方 NeoForge `9.6.1+1.21.1`（2026-11-25） | — | 5.x 的 identifier 型 legacy API 标记 `ScheduledForRemoval(inVersion="1.21")`，1.21 分支已删；`ICurioItem` 方法签名普遍改为 `(SlotContext, ItemStack)` 形态 | 高 |
| terrablender 3.0.1.10 | 官方 `4.1.0.8`（2025-01-05，beta，forge/neoforge/fabric 同版） | — | 版本区间 `[3.0.1.10,4)` 在 1.21.1 需改为 `[4.1.0.8,5)`；该版本后 **1.21.1 无更新**，上游重心已转向更高版本 | 高 |
| patchouli 1.20.1-85-FORGE | 官方 `1.21.1-93-neoforge`（2026-03-08），另有 `1.21.1-92` | — | 书页 JSON/序列化随 1.20.5 数据组件与注册改动调整；具体 schema 差异未找到证据 | 高 |

**一句话结论**：神秘（TC4R）与星辉（AS）在 1.21.1 NeoForge 都有**上游/移植方官方**发行，Astra 的「神秘 EV/IV」「星辉 EV/IV」两条推进线可以迁移；**Pollution 归零**，因此「污染联动 + 亚尔夫海姆航标 + 魔力（`pollution:impuremana`）采掘」三块在 1.21 必须删除、自建替代或推迟；Botania 只能靠非官方 Revived，且**不保证与 TC4R 附属的 Botania 联动接口一致**。

---

## ② 逐项证据

### 2.1 Thaumcraft 4R（TC4R）

| 事实 | 证据 |
|---|---|
| 项目定位为「现代 Minecraft 的 TC4 下载与附属分发入口」，版本矩阵明确 `1.20.1 / Forge / Java 17` 与 **`1.21.1 / NeoForge / Java 21`** 两条运行包 | `https://github.com/thaumcraft-port/thaumcraft-4r`（README，抓取 2026-12-12）`[官方]` |
| 每个构建**同时**产出双平台运行包与 dev 包；最新 `Build 20795`（v2）发布于 **2026-12-08**，资产含 `1.21.1-neoforge-20795-v2.zip`（SHA-256 `32151022…867d`）与 `-dev.zip` | `https://github.com/thaumcraft-port/thaumcraft-4r/releases/tag/build-20795-20261208T094117Z-320a8a` `[官方]`；发布列表页显示 20775→20795 共 11 个构建都在 2026-11-18 至 12-08 之间，均含 1.21.1 资产 `[官方]` |
| 1.21.1 运行包内容：`forbidden_magic, nodalmechanics, tainted_magic, thaumcraft, thaumicbases, thaumictinkerer, warptheory`（与 1.20.1 包同名单） | 同上 20795 发布页 `[官方]` |
| 前置版本核对日期 **2026-10-27**：Curios `9.5.1+1.21.1`（本体必需）、TerraBlender `4.1.0.8`（本体必需）、JEI `19.36.0.360–19.70.0.460`、Jade `15.10.5–15.10.6`、Crafting Tweaks `21.1.1–21.1.11`、KubeJS `2101.7.2-build.270–377`、Rhino `2101.2.7-build.81–91`、AE2 `19.2.17–19.2.18`、Botania **「No matching published release」**、CC:T `1.120.2`（上游 Alpha）、Blood Magic→**NeoVitae 1.1.34–1.1.48**、Mana and Artifice **仅 1.20.1** | `https://github.com/thaumcraft-port/thaumcraft-4r/blob/main/README.zh-CN.md`（同 En README）`[官方]` |
| 附属 1.21.1 版本号形如 `X-1.21.1-port.0.1.0-20759`（与 1.20.1 的 `…-20772` 同一版本方案，仅平台段不同）；索引快照 2026-11-04T05:54Z | `https://github.com/thaumcraft-port/thaumcraft-addons`（含 `catalog/mods.json`）`[官方]` |
| ThaumicEnergistics 1.21.1 = `2.4.17-alpha`（文件名 `2.4.18-alpha`）；Thaumic Bases 1.21.1 **仅实验通道** | 同上 `[官方]` |
| 本地 1.20.1 工件依赖声明：`curios [5.14.1+1.20.1,6)`、`terrablender [3.0.1.10,4)`，均 `mandatory=true` | `[本地]` `forge-1.20.1-47.4.29-mdk/libs/thaumcraft-forge-4.2.3.5-1.20.1-port.0.1.0-20772.jar` 内 `META-INF/mods.toml`；bundle 记录见 `libs/bundle.json:378-392` |
| 许可证：bundle 记为 **All Rights Reserved**；本地 JAR 内无 LICENSE/NOTICE 文件，仓库只分发编译产物（无公开 `src/`） | `[本地]` `libs/bundle.json:387`；`[官方]` 仓库页文件列表 |
| **未找到证据**：1.21.1 dev 包内部包名（1.20.1 为 `dev.tc4port.thaumcraft.*`）是否完全同名；有无 1.21.x（非 1.21.1）构件；附属 API 与 ASTRA 反射调用点的逐项对照 | — |

### 2.2 Pollution（MineRealms 移植）

| 事实 | 证据 |
|---|---|
| 仓库定位为「1.20.1 Forge 移植版」，版本矩阵只写 `Minecraft 1.20.1 / Forge 47.4.23`、`Java 17`、GTCEu `7.5.3` | `https://github.com/MineRealms/Pollution-Unofficial-1.20.1`（README，抓取 2026-12-12）`[官方]` |
| **分支只有 `master`（2026-11-17）**，不存在 1.21 分支 | `https://github.com/MineRealms/Pollution-Unofficial-1.20.1/branches` `[官方]` |
| TC4R 附属索引把 `Pollution Unofficial` 标注「**仅 1.20.1**」 | `https://github.com/thaumcraft-port/thaumcraft-addons` `[官方]` |
| 上游血统：1.12.2 的 GTQT 特供模组（GTCEu + TC6 联动），GPL-3.0；MineRealms 移植沿用 **AGPL-3.0-or-later** | `https://www.mcmod.cn/class/13473.html`、`https://github.com/MineRealms/Pollution-Unofficial-1.20.1` `[索引/官方]` |
| 本地 1.20.1 强制依赖：`thaumcraft ≥4.2.3.5-1.20.1-port.0.1.0-20772`、`astralsorcery ≥1.20.1.0`、`gtceu ≥7.5.3`、`curios [5.14.1,6)`、`terrablender [3.0.1.10,4)`；可选 jei/kubejs/botania/ae2/… | `[本地]` `libs/pollution-1.20.1-1.0.0-1.20.1-port.0.1.0.jar` 内 `META-INF/mods.toml`；bundle `libs/bundle.json:306-319` |
| 1.21.1 侧 GTCEu 现状：Modrinth 1.21.1 发行最新为 `mc1.21.1-7.0.2`（2025-07-20，**beta**），更早 7.0.0/7.0.1 为 beta/alpha；官方 `1.21` 分支 2026-12-12 仍在提交（源码活跃，发行滞后） | `https://api.modrinth.com/v2/project/gregtechceu-modern/version?game_versions=[1.21.1]` `[索引]`；`https://github.com/GregTechCEu/GregTech-Modern/branches` `[官方]` |
| GTCEu 7.0.0（1.21.1 首发）明示「重新设计了所有内容的注册方式」「重新设计配方修改器与超频」「配方/机器 KJS 注册重做」 | `https://bbsmc.net/mod/gregtechceu-modern/version/mc1.21.1-7.0.0`（转载官方 changelog）`[索引]` |
| 同名易混淆项：**Pollution of the Realms（AdPother, EnderLanky）** 是另一套「烟尘/酸雨」环境模组，1.21.1 NeoForge 活跃（9.1.17.0，2026-12-05），**没有 GT 消声仓排放、灵气/咒波、源质或 Alfheim 概念**，不可当作 Pollution 的替代 | `https://curseforge.com/minecraft/mc-mods/pollution-of-the-realms/files/10061011` `[索引]` |
| **未找到证据**：MineRealms 或其他任何人正在做 Pollution 的 1.21 移植；pollution 是否有 1.21 计划 issue | — |

### 2.3 Astral Sorcery

| 事实 | 证据 |
|---|---|
| 上游官方仓库默认分支即 **`1.21.1`**，README 写明「a magic mod for Minecraft **NeoForge**」 | `https://github.com/HellFirePvP/AstralSorcery` `[官方]` |
| `gradle.properties`（1.21.1 分支）：`minecraft_version=1.21.1`、`neo_version=21.1.252`、`mod_version=2.0.3`、`mod_license=All Rights Reserved`；依赖 `observerlib 1.10.3.31`、`jei 19.57.0.449`、`gander 0.2.31`、`curios 9.5.1+1.21.1`、`jade 15.10.3` | `https://raw.githubusercontent.com/HellFirePvP/AstralSorcery/1.21.1/gradle.properties` `[官方]` |
| 1.21.1 发行版本序列（社区索引）：`2.0.0`（2024-09 声明支持 1.21.1）、`2.0.1`（2026-09-26/27）、`2.0.2`（2026-10-12）、`2.0.3`（2026-10，最新 `AstralSorcery-2.0.3.59.jar`） | `https://mcreference.com/mods/astral-sorcery`、`https://www.mcmod.cn/class/639.html`（更新日志 2.0.0.3 2026-09-24、2.0.1.20 2026-09-27）`[索引]` |
| 支持矩阵：AS 只有 **1.21.1 NeoForge** 一档现代版本（1.16.5 及更早为 Forge） | `https://www.mcmod.cn/class/639.html` `[索引]` |
| 1.21.1 保留 Astra 依赖的注册 ID：`astralsorcery:liquid_starlight`（`FluidLiquidStarlight("liquid_starlight")`，`DeferredRegister.create(BuiltInRegistries.FLUID, …)`）、`glass_lens`、`rock_crystal`、`attuned_rock_crystal`、`aquamarine`、`starmetal_ingot`、方块 `lightwell`/`lens`/`prism`/`celestial_gateway` | `https://raw.githubusercontent.com/HellFirePvP/AstralSorcery/1.21.1/src/main/java/hellfirepvp/astralsorcery/common/lib/FluidsAS.java`、`…/ItemsAS.java` `[官方源码]` |
| Astra 的 mixin 目标 `hellfirepvp.astralsorcery.common.focal.FocalPointManager` 在 1.21.1 仍存在 | `https://github.com/HellFirePvP/AstralSorcery/tree/1.21.1/src/main/java/hellfirepvp/astralsorcery/common/focal` `[官方]` |
| 1.21.1 新增/重构类：`RegistriesAS`、`DataComponentsAS`（1.20.5 数据组件）、`LumenAS`、`StarlightNetworkNodesAS`、`ObserversAS`、`PerksAS` | 同上 `common/lib` 目录列表 `[官方]` |
| 本地 1.20.1 fork（MineRealms）声明 `curios` 与 `botania` 均为 **optional**，无 observerlib 依赖 | `[本地]` `libs/AstralSorcery-1.20.1.0.jar` 内 `META-INF/mods.toml` |
| **未找到证据**：官方 2.0.x 与 1.16.5/1.20.1 fork 的逐项内容对照（星座、祭坛、Perk 树、结构）；2.0.x 是否有 Forge 1.21.1 构件（第三方镜像声称 `NeoForge, Forge`，与 mcmod「仅 NeoForge」冲突，未采信） | — |

### 2.4 Botania

| 事实 | 证据 |
|---|---|
| Modrinth 官方版本列表：**没有任何 1.21 / 1.21.1 条目**；最新为 `1.20.1-456-forge`（2026-09-17）与 `1.20.1-456-fabric` | `https://api.modrinth.com/v2/project/botania/version` `[索引]` |
| 官方 maven 存在 `botania-neoforge-1.21.1/` 目录，但**只有 `448-SNAPSHOT` 至 `457-SNAPSHOT`**（457 为 2026-10-11）；README 明说 SNAPSHOT「may be broken」「do not rely on」 | `https://maven.blamejared.com/vazkii/botania/botania-neoforge-1.21.1/`、`https://github.com/VazkiiMods/Botania`（默认分支 `1.20.x`）`[官方]` |
| TC4R 官方 README 对 1.21.1 的 Botania 栏位写「**No matching published release**；NeoForge development snapshots are not installable releases」 | `https://github.com/thaumcraft-port/thaumcraft-4r/blob/main/README.zh-CN.md` `[官方]` |
| 社区非官方移植 **Botania Revived**（VelronDevs，Botania License，非官方背书）：NeoForge 1.21.1（需 `21.1.240+`）、版本 `1.0.0`(2026-10-04) → `3.0.1`(2026-12-11)，另规划 26.1.2；保留 `botania` modid 与命名空间，新增 Wither Mana Rose 等模块；**明示「按官方 Botania 编译的附属不一定兼容此移植」** | `https://moddex.gg/mod/botania-revived`、`https://legacy.curseforge.com/minecraft/mc-mods/botania-revived/files/all`、`https://mineuniverse.net/mod/botania-revived` `[索引]` |
| 官方 1.20.1 强制前置 Patchouli（≥1.20.1-83），Curios 为集成而非强制 | TC4R 依赖表；本地 `[本地]` `bundle.json:292-303`（Patchouli 1.20.1-85） |
| **未找到证据**：Alfheim 维度在 Revived / 官方 1.21.1 快照中的实现状态；mana 数值、花种清单的逐项差异 | — |

### 2.5 传递依赖

| 依赖 | 1.21.1 状态 | 证据 |
|---|---|---|
| Curios | `9.2.0`(2025-01-10) → **`9.6.1+1.21.1`（2026-11-25）**，NeoForge；`9.5.1` 修世界载入崩溃 | `https://api.modrinth.com/v2/project/curios/version?game_versions=[1.21.1]` `[索引]` |
| Curios API 差异 | 1.20.x 的 identifier 型旧方法带 `@Deprecated(forRemoval=true) @ApiStatus.ScheduledForRemoval(inVersion="1.21")`（`canRightClickEquip`、`getAttributeModifiers(String…)`、`curioBreak(stack,…)`、`canSync(String…)`、`getDropRule(LivingEntity…)` 等），1.21 分支已移除；新签名统一带 `SlotContext` | `https://github.com/TheIllusiveC4/Curios/blob/1.20.x/src/main/java/top/theillusivec4/curios/api/type/capability/ICurioItem.java` `[官方源码]`；`https://modrinth.com/mod/curios/changelog` `[索引]` |
| TerraBlender | 1.21.1 版本 `4.0.0.2`（2024-08-24）→ **`4.1.0.8`（2025-01-05，beta）**，此后无 1.21.1 更新；forge/neoforge/fabric 同版本号 | `https://api.modrinth.com/v2/project/terrablender/version?game_versions=[1.21.1]` `[索引]` |
| Patchouli | `1.21-87`(2024-09-01) → **`1.21.1-93-neoforge`（2026-03-08）**，另有 `1.21.1-92`(2025-08-03) | `https://api.modrinth.com/v2/project/patchouli/version?game_versions=[1.21.1]` `[索引]` |
| GTCEu（Pollution/Astra 配方的共同底座） | 1.21.1 发行 `mc1.21.1-1.4.x`(2024-08~10) → `7.0.0`(2025-07-13) → **`7.0.2`（2025-07-20，beta）**；本地另有 `gtceu-1.21.1-8.0.0-snap-sources.jar` | `[索引]` Modrinth API；`[本地]` `.local-cache/1.21-audit/dl/` |
| GT API 影响（直接命中 Astra 的 import） | 1.20.1：`com.gregtechceu.gtceu.common.data.{GTItems,GTMaterials,GTRecipeTypes}`；1.21.1 源包已迁到 `com.gregtechceu.gtceu.data.item.GTItems` / `data.material.GTMaterials` / `data.recipe.GTRecipeTypes`（`GTValues.VA` 保留；`SENSOR_IV`→`iv_sensor`、`ELECTRIC_PUMP_IV`→`iv_electric_pump`、`BATTERY_HV_LITHIUM` 均保留） | `[本地]` `dl/gtceu-1.21.1-sources.jar` 目录与 `GTItems.java:531/745/1404`、`GTValues.java:57` |

---

## ③ 对 Astra 魔法推进与 HV 路线的影响

### 3.1 直接可迁移部分（神秘/星辉 EV–IV 发动机）

四条推进方案与六条核心配方在 1.21 所需的**全部外部注册项仍然存在**：

| Astra 引用（本地） | 1.21 对应 | 结论 |
|---|---|---|
| `thaumcraft:thaumium_ingot` / `salis_mundus` / `fire_shard` / `order_shard`（`hv/gt/ArcaneRecipes.java:47-48`） | TC4R 1.21.1 运行包本体（20795） | 保留，需实测 ID |
| `astralsorcery:glass_lens` / `rock_crystal` / `attuned_rock_crystal`（`ArcaneRecipes.java:74-75`） | AS 1.21.1 `ItemsAS` 同名 | 保留 |
| `astralsorcery:liquid_starlight`（`ArcaneRecipes.java:76`） | AS 1.21.1 `FluidsAS` 同名 | 保留（星能推进主原料仍成立） |
| `astralsorcery:liquid_starlight_bucket`（`station/StationModuleVerification.java:519`） | AS 1.21.1 同族机制（`liquid_starlight_bucket`） | 保留 |
| `thaumcraft:warded_jar` + `dev.tc4port.thaumcraft.api.*` 反射（`station/StationScience.java:183-205`、`StationModuleVerification.java:561-568`） | TC4R 1.21.1 存在 warded jar；**反射类名需用 1.21.1 dev zip 复核**（未验证） | 中风险 |
| `Mixture`/`FluidType` 自建（`hv/ArcaneContent.java:112+`） | Forge `FluidType`/`ForgeFlowingFluid` → NeoForge `FluidType`/`BaseFlowingFluid` + `IClientFluidTypeExtensions` 移至 `net.neoforged.neoforge.client.extensions.common`（AS 1.21.1 `FluidsAS` 即此写法） | 机械重写 |
| `ModList.get().isLoaded("thaumcraft"/"astralsorcery")`（`ArcaneContent.java:73-75`） | NeoForge 同样提供 `ModList` | 保留 |

### 3.2 1.21 直接失效部分（全部指向 Pollution）

| 功能 | 本地依据 | 1.21 后果 |
|---|---|---|
| 神秘推进「要素流体」配方 `thaumic_propellant_essentia`（乙醇+火碎片+`pollution:infused_energy`+`pollution:infused_order`） | `ArcaneRecipes.java:64-70` | **整条消失**；只剩「魔尘+火/秩序碎片+乙醇」的纯 TC4R 版本（`ArcaneRecipes.java:60-63`），原料更贵 |
| 星辉「工业透镜」替代配方 `starlight_focus_industrial`（`pollution:astral_lens_basic`） | `ArcaneRecipes.java:80-84` | 消失；只剩 `glass_lens`+`rock_crystal` |
| 亚尔夫海姆航标 `alfheim_navigator`（需 `pollution:moonlight_resin`） | `ArcaneRecipes.java:34-43` | 消失 |
| 亚尔夫海姆维度与往返（`pollution:alfheim`、矿脉、原生门） | `hv/AlfheimTravel.java:38`、docs/37 `13 | **完全缺失**：Astra 没有自己的 alfheim 维度，Botania 的 alfheim 也不是 `pollution:alfheim` |
| 亚尔夫海姆准入：`alfheimEnabled()` 同时要求 `pollution` + `botania`（且两种 IV 方案启用） | `hv/ArcaneContent.java:79-83` | 恒 false；航标物品仍注册但不生效 |
| 魔力采掘 `pollution:impuremana` | `mining/SpaceMining.java:116` | 流体缺失，需换源或砍掉该分支 |
| 月光树脂（站点工业配方） | `compat/industry/AstraIndustryRecipes.java:85` | 同上 |
| 工业光井代理（450 mB/200t 星能） | docs/37 `5；`compat/industry/IndustryVerification.java:68` | 消失；只剩 AS 原生光井（产量受天空/时间约束，docs/37 已警告其判定不等价于遮挡检测） |
| 污染（`PollutionData`/`PollutionEngine`）与 GCYR 燃料桥 | `compat/GcyrCompatibility.java:99`、`gcyr/mixin/PollutionLegacyGcyrFuelMixin.java:15` | 消失；无替代实现 |

### 3.3 对 HV 路线的判断

1. **HV 化学首航不受影响**：`HvRecipes`/`LunarRecipes`/`StationRecipes` 只依赖 GT 物品（`gtceu:liquid_oxygen`、`gtceu:light_fuel`、`gtceu:oxygen` 等）与 Astra 自有注册项，魔法模组全部是可选项（`ArcaneContent.enabled` 的 `CHEMICAL -> true`）。
2. **真正的 HV 风险来自 GT，不是魔法**：GTCEu 1.21.1 停在 `7.0.2`（beta），且 7.0.0 重写了注册/配方/超频；Astra 现用 `common.data.*` 包路径在 1.21.1 已迁到 `data.*`，`gtceu:*` 物品 ID 需逐项复核（`rocket_fuel`、`rp_1_rocket_fuel`、`kerosene`、`light_fuel`、`liquid_oxygen` 本次**未逐项验证**）。
3. **魔法路线定位不变**：EV–IV 平价平替的「燃料 + 聚焦器/喷注器」链路在 1.21 仍可成立（TC4R + AS 都在），但**成本结构变化**：失去 Pollution 的要素流体与工业透镜后，神秘推进剂要按「魔尘+碎片」计量、星辉要按「自然光井或晶体」计量，需重新做成本表，不能沿用 docs/37 `3 的数值。
4. **Alfheim 任务奖励**（精灵尘/妖精石英/龙石/源质金属矿脉）在 1.21 没有任何来源，属于整块内容缺失，不是配方微调。

---

## ④ 迁移与替代方案

| 目标 | 建议 | 代价/前置 |
|---|---|---|
| 保住 TC4R 生态 | 直接使用 TC4R 官方 `1.21.1-neoforge-<build>.zip`（固定构建号 + 校验 SHA-256），Curios `9.5.1+`、TerraBlender `4.1.0.8` | TC4R 为 **ARR**：只能依赖其发行包与 dev API，不得反编译再分发；TerraBlender 1.21.1 版本已停止更新，锁死 4.1.0.8 |
| 保住星辉 | 改用**上游官方 AS 2.0.x（NeoForge 21.1.252+）**，放弃 MineRealms 1.20.1 fork 作为 1.21 目标 | 新增 observerlib + gander 硬前置；2.0.x 为重写线，玩法完整度需实机核对；ARR |
| 保住植物魔法功能 | 选 **Botania Revived**（非官方，NeoForge 21.1.240+，3.0.1）并接受「与官方附属 API 不兼容」的风险；或直接把 Botania 从 1.21 配方中降级为纯可选装饰 | Revived 需 Patchouli 1.21.1-93；TC4R/Forbidden Magic 的 Botania 联动在 1.21.1 **无官方支持**，只能在 Revived 上单独验证 |
| Pollution 污染玩法 | 三条路：**(a)** 1.21 主线不带 Pollution，把污染定位为 1.20.1 分支专属；**(b)** 自建最小「GT 消声仓排放 + 区块标量」适配器（AGPL 上游代码不可直接抄，需自写或遵守 AGPL）；**(c)** 不采用 `Pollution of the Realms` 顶替（设计不同，且无灵气/源质/消声仓概念） | (b) 相当于重做 Pollution 的 GT 侧 1/3，工作量以「周」计；(a) 代价最低 |
| Alfheim | 自建 `immersiveastra:alfheim` 维度（地形可用 Botania Revived 方块，或自备生成器），保留 `AlfheimTravel` 的「任务账本准入 + 航标物品 + `/astra alfheim return`」契约，仅替换维度键与生成器；或删除航标与相关配方/权限字段 | 需重做维度生成、矿脉、原生门；`AlfheimTravel.java:38` 单点改动 + datapack |
| 魔力采掘 `impuremana` | 改为 Botania 的 mana 语义（花瓣/魔力池）或换成 Astra 自建流体；否则删除该分支 | `SpaceMining.java:116` 一处入口 + 配方守卫 |
| 魔法推进配方 | 保留 6 条核心配方，**删除 4 条 Pollution 守卫配方**（`thaumic_propellant_essentia`、`starlight_focus_industrial`、`alfheim_navigator` 及月光树脂相关），重新做「无 Pollution」成本表 | `ArcaneRecipes.java:34-92` 已有 `ModList`/注册表双守卫，删代码即可，不会崩 |
| GT 侧 | 先按 `data.item.GTItems`/`data.material.GTMaterials`/`data.recipe.GTRecipeTypes` 迁移 import，再逐项核对 `gtceu:` 流体 ID 与 `GTValues.VA` 语义 | 与 1.21 GT 审计组交叉确认 |
| 许可证态度 | TC4R/AS 均为 ARR（不可分发改动版）；Pollution 为 **AGPL-3.0-or-later**（任何二次分发须 AGPL 且保留署名）；Botania 为 Botania License（允许改版分发但须署名、注明改动、不得收费）；Curios/Patchouli/TerraBlender 为宽松或 LGPL/CC | 若为了 1.21 自写污染适配器，**不能复用 Pollution 代码**（AGPL 传染），只能按公开行为契约重写 |

### 建议的落地顺序（仅建议，未执行）

1. 固定 1.21.1 目标组合：NeoForge 21.1.x + GTCEu（待 GT 组结论）+ TC4R 20795 系列 + AS 2.0.3 + Curios 9.6.1 + TerraBlender 4.1.0.8 + Patchouli 1.21.1-93。
2. 先做「无 Pollution」的魔法子集：删 4 条守卫配方，跑通 TC4R/AS 物品 ID 与 `dev.tc4port` 反射调用。
3. 再决定 Alfheim：自建维度（推荐）或整块删除；两者都要同步更新任务账本与 `HvProgramData` 的 `alfheim` 标记，避免旧存档字段悬空。
4. Pollution 只作为 1.20.1 分支的差异化内容保留，并在文档中明确「不可迁移项清单」。

---

## 附：本次检索到但**未采信/未验证**的条目

- `minecraftelt.ru` 的「Thaumcraft 4 reforged」页面（下载托管在 Google Drive，声称 Forge/NeoForge/Fabric 三平台）——**非官方，无可核验仓库与校验和，未采信**。
- `Salossov/AOP-Thaumcraft-4` 系列（1.21.1 NeoForge，含 AOPTC4-Forbidden-Magic / Thaumic-Tinkerer / Thaumic-Energistics，最后提交 2026-11-01，0 star）——属于**另一条独立移植线**，与本地 TC4R 血统不同，若采用等于同时换本体与附属来源，**不建议混用**。
- `mcreference.com` 声称 AS 1.21.1 同时支持 Forge 与 NeoForge——与 mcmod「仅 NeoForge」及 AS 官方 `gradle.properties`（`neo_version`、`neoforge.mods.toml`）冲突，按 NeoForge-only 处理。
