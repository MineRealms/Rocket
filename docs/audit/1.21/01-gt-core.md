# ROCKET / immersiveastra —— 1.21 依赖审计 第 1 组：GTCEu 工业核心及 GT 附属

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计对象：`H:/MinecraftMods/ROCKET`（Forge 1.20.1 / 47.4.29）
- 审计日期：2026-12-12
- 方法：本地 JAR 反编译/解包（jar + javap + sources jar）＋ 官方 Maven 元数据 ＋ GitHub/Modrinth API ＋ WebSearch
- 本组只做调查，未修改任何项目源码

> 说明：网络侧 `api.github.com` 被代理拦截（返回空），但 `maven.gtceu.com`、`raw github release 资源`、`api.modrinth.com` 可直连；GitHub 网页通过 WebSearch/WebFetch 抓取。凡"本次检索未覆盖"处已单列。

---

## ① 结论速览表

| 依赖（现版本） | 1.21 / 1.21.1 同等实现 | 缺失 / 说明 | API 差异等级 | 置信度 |
|---|---|---|---|---|
| **GTCEu Modern `gtceu` 1.20.1-7.5.3** | **有，但仅 NeoForge**。1.21.1 通道：稳定版 `7.0.2`（2025-07-20）+ 持续滚动 `8.0.0-SNAPSHOT`（今日 2026-12-12 12:17 仍在出构建，build 158）。工件 `com.gregtechceu.gtceu:gtceu-1.21.1:<ver>`，仓库 `https://maven.gtceu.com`。**1.21 无 Forge 版** | 1.21.1 稳定版 7.0.2 落后 1.20.1 主线 7.1→7.5 约 9 个月的功能；8.0.0 快照与 1.20.1 8.0.0 快照同代（内容基本追平）。1.21 侧曾长期以 1.20.1 为主、1.21 为跟随分支 | **极高**（见 ③）；且属"换加载器"级别 | 高 |
| **GTCA（GT Community Additions）2.3.0** | **无 1.21**。Modrinth 全量版本仅 `1.20.1 / forge`，最新 2.2.0（2026-08-24）；本地 2.3.0 为自建/未发布构建 | 全部多方块与新燃料/化工链在 1.21 无对应；需等作者移植或自维护 | 不适用（无 1.21 依赖） | 高 |
| **GTNN（GT--）1.3.10** | **有限度**。1.3.x 全系仅 `1.20.1 / forge`（1.3.10 于 2026-09-07）；仅老版 `1.0.8b`（约 2 年前）提供过 1.21 NeoForge | 1.3.x 内容（火箭引擎、Naquadah 发电、脱水机、精密装配等）在 1.21 无 1.3 等价版本 | 不适用 | 高 |
| **GTOCore（GT Odyssey 核心）** | **无 1.21**。CurseForge/GitHub 明确 `Minecraft 1.20.1, Forge`，且仅面向 GTO 整合包，要求 Java 25 ＋ GTO 自维护的 GTM/AE2/Botania 分支 | 完全不适用于本项目 | 不适用 | 高 |
| **GTM / "GTO Edition" 分支** | 存在（`GregTech-Odyssey/GregTech-Modern`），但仍是 1.20.1 Forge 分支、modid 仍为 `gtceu` | 不代表 1.21 有 GTO 版本 | 不适用 | 中高 |

**一句话结论**：1.21 侧 GTCEu 有官方同等实现（NeoForge），但① 必须放弃 Forge；② 稳定版落后主线一年；③ 三个 GT 附属全部没有 1.21 版本。Astra 的 GT 依赖面是"深耦合"（426 处 import / 69 文件），迁移成本主要不在"有没有"而在"加载器 + API 重写 + 附属内容消失"。

---

## ② 逐项证据

### 2.1 项目内基线（本地实测，非网络证据）

| 事实 | 证据 |
|---|---|
| GTCEu JAR | `forge-1.20.1-47.4.29-mdk/libs/gtceu-1.20.1-7.5.3.jar`，`META-INF/mods.toml`：`modId=gtceu`、`version=7.5.3`、`modLoader=javafml`、`loaderVersion="[47,)"`、依赖 `forge [47,)`、`minecraft 1.20.1`、内嵌 `ldlib [1.0.40.b,)` 与 `configuration [2.2.0,)` |
| GTCA JAR | `gtca-1.20.1-2.3.0.jar`：`modId=gtca`、`version=2.3.0`、依赖 `gtceu [7.2.0,)`、`minecraft 1.20.1` |
| GTNN JAR | `gtnn-1.3.10.jar`：`modId=gtnn`、`version=1.3.10`、依赖 `gtceu [1.4.1,)`、可选 `ad_astra [1.15.18,)` |
| 源码 import 实测 | `grep -rn "com.gregtechceu" src --include=*.java` → **426 行 / 69 文件**（含 static import 与通配 import）。任务书给的"388 处 / 64 文件"应为只计 `^import` 精确匹配的口径，两者不矛盾；本报告以实测 426/69 为准 |
| 使用最重的类 | `MetaMachine`(24)、`GTValues`(23)、`GTMaterials`(17)、`GTMachines`(16)、`GTBlocks`(15)、`GTRecipeTypes`(14)、`GTItems`(12)、`TagPrefix.*`(11 static)、`GTRecipe`(10)、`MultiblockControllerMachine`(10)、`MachineDefinition`(10)、`GTCEuAPI`(10) |
| 注册方式 | Astra 已使用 registrate 链：`LaunchComplexRegistration.java:23`（`GTRegistrate.create`）、`:29`（`registerEventListeners(bus)`）、`:34`（`REGISTRATE.multiblock("launch_complex", ...)`）→ 与 1.21 的高层写法**同源**，这是最大的好消息 |

### 2.2 GTCEu 1.21 / 1.21.1 官方状态

| 证据 | 内容 | URL / 日期 |
|---|---|---|
| 官方 README | "GregTech:CEu for modern Minecraft versions — **MinecraftForge (1.20.1) & NeoForge (1.21.1+)**"；依赖写法 `implementation "com.gregtechceu.gtceu:gtceu-${mc_version}:${gtm_version}"`，仓库 `https://maven.gtceu.com`（`includeGroup 'com.gregtechceu.gtceu'`） | github.com/GregTechCEu/GregTech-Modern（README），抓取于 2026-12-12 |
| Maven 元数据（1.21.1） | artifactId `gtceu-1.21.1`；`<release>7.0.2</release>`，`<latest>8.0.0-SNAPSHOT</latest>`；版本序列：`1.4.4/1.4.5/1.4.6 → 7.0.0/7.0.1/7.0.2 → 7.1.0-SNAPSHOT → 7.4.1-SNAPSHOT → 7.5.0-SNAPSHOT → 7.5.2-SNAPSHOT → 8.0.0-SNAPSHOT`；`lastUpdated=20261212121733` | https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.21.1/maven-metadata.xml |
| 快照实况 | `gtceu-1.21.1-8.0.0-20261212.121730-158-sources.jar`（build 158，**今天 12:17**），已下载并解包核对 | https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.21.1/8.0.0-SNAPSHOT/ |
| 1.20.1 对照 | `<release>7.5.3</release>`、`<latest>8.0.0-SNAPSHOT</latest>`，`lastUpdated=20261211200219` → **两分支已并轨到 8.0.0-SNAPSHOT**，1.20.1 仍是主发布通道（8.0.0 也未发布正式版） | https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.20.1/maven-metadata.xml |
| GitHub Releases | 今日（2026-12-12 12:17）有 `latest-1.21` 滚动 tag："The latest build of GTM for Minecraft 1.21"；2026-12-11 20:06 有 `1.20.1-8.0.0 SNAPSHOT`（Pre-release），changelog 顶部即"Update v8 to latest 1.20.1 #4629" | https://github.com/GregTechCEu/GregTech-Modern/releases |
| 正式版发布节点 | `v7.0.0-1.21.1` 2025-07-13、`7.0.1` 2025-07-14、`7.0.2` 2025-07-20；`v7.5.3-1.20.1` 2026-04-12 | https://github.com/GregTechCEu/GregTech-Modern/releases/tag/v7.0.0-1.21.1 ； https://www.curseforge.com/minecraft/mc-mods/gregtechceu-modern/files/6792853 |
| 发行渠道 | Modrinth 上 1.21.1 最新公开版 = `mc1.21.1-7.0.2`（`neoforge`，2025-07-20），兼容声明 **1.21–1.21.1**；1.21.1 全系仅 `neoforge` 加载器 | https://api.modrinth.com/v2/project/gregtechceu-modern/version?game_versions=["1.21.1"] |
| 是否仍以 1.20.1 为主 | **是**。1.20.1 有 7.5.x 正式版与独立开发线；1.21.1 自 2025-07 后 5 个月无正式版，只靠 7.x/8.x SNAPSHOT 跟进 1.20.1 的合并 | 同上 Maven/Release 证据 |
| 1.21 早期 Forge 痕迹 | CurseForge 文件 `gtceu-1.21-1.3.0-slim.jar`（2024-06-13）标注"Mod Loaders: Forge / 1.21"，但同期 changelog 已写"1.21 IS A VERY BREAKING UPDATE"，且现 Maven `gtceu-1.21` 路径已 **404**。倾向判定为 CurseForge 早期 NeoForge 的标注错误，**不建议据此认为存在 Forge 1.21 版**（中等置信） | https://www.curseforge.com/minecraft/mc-mods/gregtechceu-modern/files/5425187 |
| 依赖链（1.21.1） | `7.0.2` pom：`ldlib-neoforge-1.21.1:1.0.35.a`、`Registrate MC1.21-1.3.0+67`、`configuration-1.21.1:3.1.0-neoforge`；`8.0.0-SNAPSHOT` pom：**已去掉 LDLib**，改为 `modularui-mc1.21.1:3.3.1-SNAPSHOT` + `Registrate MC1.21-1.3.0+67` + `configuration-1.21.1:3.1.1-neoforge` | 两个 pom.xml（maven.gtceu.com） |
| 8.0.0-SNAPSHOT 实际在跑 1.21.1 | 社区 issue #5734（2026-12-03）报错栈：`gtceu@8.0.0-SNAPSHOT+4b71606` … `Minecraft Version 1.21.1 NeoForge` | https://github.com/GregTechCEu/GregTech-Modern/issues/5734 |

**未覆盖**：GitHub 分支列表接口（`api.github.com/.../branches`）被代理拦截，未能确认 `1.21` 分支的最新 commit 数与 PR 合并节奏；仅通过 release/CI 产物间接确认其活跃。

### 2.3 GT 附属现状

| 依赖 | 现状 | 证据 |
|---|---|---|
| GTCA | 版本全表只有 1.20.1/forge；`2.2.0`（2026-08-24）为最新公开版，`2.1.0-beta` 2025-12-09；依赖说明"GTCEu 1.6.1+（自 1.2.0）；7.0.0+（自 2.0.0）；7.2.0+（自 2.1.0）"，GTNN 1.1.2+ 可选 | https://api.modrinth.com/v2/project/jIPykDYO/version ； https://mineuniverse.net/mod/gt-community-additions |
| GTNN | `1.3.10`（2026-09-07）、`1.3.9`…全为 1.20.1/forge；1.21 只有 2024 年的 `1.0.8b`（"update to 1.21"，neoforge） | https://api.modrinth.com/v2/project/gtnn/version ； https://modrinth.com/mod/gtnn/version/wz24Nljj |
| GTOCore | "The core mod of the GregTech Odyssey modpack (**Minecraft 1.20.1, Forge**)"，需 Java 25 + GTO 版 GTM/AE2/Ars/Botania；最新文件名 `gtocore-forge-1.20.1-26.11.5.jar`（2026-11-17） | https://www.curseforge.com/minecraft/mc-mods/gtocore ； https://github.com/GregTech-Odyssey/GTOCore-Main |
| GTO Edition GTM | modid 仍需为 `gtceu` 以兼容附属；发布在 `https://gtodyssey.com/maven/releases`，坐标 `gtceu-1.20.1-forge-1.20.1` | https://www.github.com/GregTech-Odyssey/GregTech-Modern |
| 替代方案 | 无官方替代。若 Astra 迁移 1.21，GTCA/GTNN/GTOCore 内容只能自建（自写 `GTRegistrate` 多方块）或接受内容缺失 | — |

---

## ③ GTCEu API 差异清单（具体到类/方法）

三套坐标必须区分清楚：**A = 1.20.1-7.5.3（现用）**、**B = 1.21.1-7.0.2（稳定）**、**C = 1.21.1-8.0.0-SNAPSHOT（今日，与 1.20.1 8.0.0 同代）**。

### 3.1 包路径迁移（B：7.0.2 一次大搬家；C：基本搬回 A 的位置）

| A（1.20.1 7.5.3，Astra 现用） | B（1.21.1 7.0.2） | C（1.21.1 8.0.0-SNAPSHOT） |
|---|---|---|
| `api.pattern.FactoryBlockPattern` / `TraceabilityPredicate` / `BlockPattern` / `Predicates` | `api.multiblock.*`（同类） | **两个类均被删除** → `api.multiblock.pattern.MultiblockPatternBuilder` / `IBlockPattern`；谓词改 `api.multiblock.MultiPredicate`（`AndPredicate`/`OrPredicate`/`Predicates`） |
| `api.pattern.util.RelativeDirection` | `api.multiblock.util.RelativeDirection` | 同 B（`api.multiblock.util`） |
| `api.data.tag.TagPrefix` | `api.tag.TagPrefix` | **回到 `api.data.tag.TagPrefix`** |
| `api.data.chemical.ChemicalHelper` | `api.material.ChemicalHelper` | **回到 `api.data.chemical.ChemicalHelper`** |
| `api.data.RotationState` | `api.machine.RotationState` | **回到 `api.data.RotationState`** |
| `api.recipe.GTRecipe` | `api.recipe.kind.GTRecipe` | **回到 `api.recipe.GTRecipe`** |
| `data.recipe.builder.GTRecipeBuilder` | `common.recipe.builder.GTRecipeBuilder` | **回到 `data.recipe.builder.GTRecipeBuilder`** |
| `common.data.GTMaterials/GTItems/GTMachines/GTBlocks/GTRecipeTypes` | `data.material.*` / `data.item.*` / `data.machine.*` / `data.block.*` / `data.recipe.*`（另有新 `data.item.GTMaterialItems`） | **全部回到 `common.data.*`**（多方块定义改放 `common.data.machines.GTMultiMachines` 等） |
| `data.recipe.CustomTags` | `data.tag.CustomTags` | **回到 `data.recipe.CustomTags`** |
| `api.capability.forge.GTCapability` | `api.capability.GTCapability` | 同 B |
| `api.data.worldgen.bedrockore/bedrockfluid.*` | `api.worldgen.bedrock*` | **回到 `api.data.worldgen.bedrock*`** |
| `api.machine.trait.RecipeLogic` / `RecipeHandlerList` | 同名 `api.machine.trait.*` | `api.machine.trait.recipe.*` |
| `api.machine.trait.NotifiableEnergyContainer/NotifiableFluidTank/NotifiableItemStackHandler` | 同名 `api.machine.trait.*` | `api.machine.trait.notifiable.*` |
| `api.gui.GuiTextures` | 同名 `api.gui.GuiTextures` | `common.mui.GTGuiTextures` |
| `api.gui.factory.MachineUIFactory` | 同名 | `api.mui.factory.MachineUIFactory` |
| `api.machine.IMachineBlockEntity` | 同名 | **删除**（机器工厂签名改为不暴露该接口；`api.block.MetaMachineBlock` 承担） |

结论：**若目标 1.21.1，唯一"包名最省事"的落点是 8.0.0-SNAPSHOT（C）**——它的 `common.data.*`、`api.recipe.GTRecipe`、`api.data.tag.TagPrefix` 等与 Astra 现有 import 完全一致，剩下一批是 `api.multiblock.*` / `mui` / `trait.*` 的局部改动。若选 7.0.2（B），则几乎 100% 的 import 行都要改包名。

### 3.2 注册机制差异

| 项 | A（7.5.3） | B（7.0.2） | C（8.0.0-SNAPSHOT） |
|---|---|---|---|
| 机器工厂 | `GTRegistrate.machine/multiblock` 存在，`MachineBuilder<DEFINITION, ?>`（**2 个泛型参数**） | 同 API，泛型收为 `MachineBuilder<DEFINITION>` | `MachineBuilder<MachineDefinition, MACHINE, S>`；`.register()` 返回 **`MachineEntry<T extends MachineDefinition>`**（`api.registry.registrate.entry`），不再直接是 `MultiblockMachineDefinition` |
| 全局 REGISTRATE | `GTRegistration.REGISTRATE` | 同 | 同（`common.registry.GTRegistration`） |
| builder 方法面 | `.langValue`/`.rotationState`/`.tier`/`.recipeType(s)`/`.appearanceBlock`/`.pattern`/`.workableCasingModel`/`.allowFlip`/`.allowExtendedFacing`/`.tooltips`/`.register` | **同名同签名，几乎无差异**（实测 1.21.1 的 `MachineBuilder`/`MultiblockMachineBuilder` 仍全部具备） | 仍具备，另加 `.themeId(...)`、`.shapeInfo/.shapeInfos` |
| 攻击点 | `gtceu` 的 `GTCEuAPI.registerEvent`/`GTRegistries` 在 B/C 仍存在（`api.registry.GTRegistries`） | | |

即：**Astra 用的 registrate 链是"跨版本最稳"的一层**（`LaunchComplexRegistration.java:34`、`TelemetryCenter.java:65` 这类代码结构可原样保留，只需改 pattern 内部与类型声明）。

### 3.3 多方块 pattern API（C 的破坏性变更，最需注意）

A / B：
```java
FactoryBlockPattern.start(RIGHT, UP, BACK).aisle(...)
  .where('S', controller(blocks(definition.getBlock())))
  .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())).build()
```
C（实测 `common/data/machines/GTMultiMachines.java:110-118`）：
```java
MultiblockPatternBuilder.start(FRONT, UP, RIGHT).slice(...)
  .where('Y', Predicates.controller(definition))          // 直接收 definition
  .where('X', blocks(CASING).and(machines(COKE_OVEN_HATCH).setMaxGlobalLimited(5)))  // .or(...) → .and(...) + machines(...)
  .build()   // 返回 IBlockPattern
```
- `aisle(...)` → `slice(...)`；`sliceRepeatable(min,max,...)`（原 `aisleRepeatable`）
- `where(char, TraceabilityPredicate)` → `where(char, MultiPredicate)`
- `Predicates.blocks(Block)` / `blocks(String)` / `air()` / `any()` / `controller(...)` 仍存在；新增 `machines(...)`、`abilities(...)`
- `RelativeDirection` 常量与 `applyVec3i`/`getRelativeFacing` 仍在（7.0.0 changelog 明说"Many of RelativeDirection's methods have been renamed"）

Astra 受影响面：8 个文件用 `FactoryBlockPattern`（`LaunchComplexRegistration.java:39-48`、`TelemetryCenter.java:69-76`、`SpaceMining.java`、`StationModules.java`、`HeavyElevatorModules.java`、`ElevatorTerminals.java`、`HvMachines.java`、`StationMachines.java`）。

### 3.4 配方 codec / 类型系统

| 项 | A | B / C |
|---|---|---|
| `GTRecipe` 实现 | `Recipe<net.minecraft.world.Container>`（1.20.1） | `Recipe<RecipeInput>`（1.21 vanilla 改了泛型）；`api.recipe.GTRecipe`（C）/`api.recipe.kind.GTRecipe`（B） |
| `GTRecipeSerializer` | 存在（`api.recipe`） | 存在，但改为 1.21 的 **`MapCodec` + `StreamCodec`** 体系：import `net.minecraft.network.codec.ByteBufCodecs/StreamCodec`、`com.mojang.serialization.MapCodec`、`RecordCodecBuilder`（实测 1.21.1 `GTRecipeSerializer.java` 头部） |
| `GTRecipeType` | `implements RecipeType<GTRecipe>` | 同（`api.recipe.GTRecipeType`，C 中路径不变） |
| `GTRecipe` 字段 | `parallels`、`subtickParallels`、`batchParallels`、`ocLevel`、`groupColor` | 去掉 `subtickParallels`/`groupColor`，新增 `batchParallels` 语义、`inputChanceLogics` 等保持一致；`GTRecipeBuilder` 仍在 `data.recipe.builder` |
| 机会系统 | 7.5.3 有 chance boosting（overclock 影响概率） | **7.0.0 起"移除 chance boosting，概率固定不随超频变化"**，仅保留给包作者的 deprecated 路径 |
| `SizedIngredient` / `Content` | 同 | 同（`api.recipe.ingredient.SizedIngredient`、`api.recipe.content.Content`） |

### 3.5 能力系统（Forge Capability → NeoForge）

| 项 | A（Forge 1.20.1） | B / C（NeoForge 1.21.1） |
|---|---|---|
| 能力载体 | `net.minecraftforge.common.capabilities.*`，`api.capability.forge.GTCapability.CAPABILITY_*` | `net.neoforged.neoforge.capabilities.BlockCapability / ItemCapability`；`api.capability.GTCapability.CAPABILITY_ENERGY_CONTAINER/CAPABILITY_ELECTRIC_ITEM/...`（实测常量名基本保留） |
| 接口 | `IElectricItem`、`IEnergyContainer`、`IEnergyInfoProvider`、`IHazardParticleContainer`… | **同名保留**（`api.capability.*`） |
| 注册方式 | `CapabilityManager`/`registerCapability` 事件 | NeoForge `RegisterCapabilitiesEvent`（`GTCapability` 内部用 `BlockCapability.create`）；`api.capability.compat.FeCompat/EUToFEProvider` 仍在 |
| 配方能力 | `api.capability.recipe.{IO, RecipeCapability, ItemRecipeCapability, FluidRecipeCapability, IRecipeHandler, IRecipeCapabilityHolder}` | **全部同名保留**（C 中路径不变），仅内部改用 codec 序列化 |
| trait 容器 | `NotifiableEnergyContainer/NotifiableFluidTank/NotifiableItemStackHandler` 构造签名 `(IRecipeHandlerHolder, ...)` | 构造签名沿用，但 C 移到 `api.machine.trait.notifiable`，且新增"多安培配方""trait priority" |
| `RecipeLogic` | `api.machine.trait.RecipeLogic` | B 同；C → `api.machine.trait.recipe.RecipeLogic` |

### 3.6 材料 / 数据系统

| 项 | A | B / C |
|---|---|---|
| `GTMaterials` / `Material` / `MaterialEntry` / `PropertyKey` / `IMaterialProperty` | `common.data.GTMaterials`、`api.data.chemical.material.*` | B：`data.material.GTMaterials`、`api.material.material.*`；C：**`common.data.GTMaterials` + `api.data.chemical.material.*`（与 A 一致）** |
| `PostMaterialEvent` | `api.data.chemical.material.event.PostMaterialEvent` | B：`api.material.material.event`；C：**回到 `api.data.chemical.material.event`** |
| `MaterialFlags.GENERATE_GEAR/ROTOR/FRAME` | 存在 | 存在（C 实测 `api.data.chemical.material.info.MaterialFlags`） |
| `TagPrefix.*` 静态成员（plate/ring/dust/ingot） | 存在 | 存在（B 换包、C 回原包） |
| `CustomTags` | `data.recipe.CustomTags` | B：`data.tag.CustomTags`；C：**回到 `data.recipe.CustomTags`** |
| `ConfigHolder` | `config.ConfigHolder` | B/C 同为 `config.ConfigHolder`（注意不是 `api.config`） |
| `GuiTextures` | `api.gui.GuiTextures` | B 同；**C → `common.mui.GTGuiTextures`**（配合 ModularUI 迁移） |
| `GTValues` 电压等级 | ULV=0, LV=1 … UHV=9, UEV=10, UIV=11, UXV=12, OpV=13, **MAX=14** | **完全一致**（C 实测 `api/GTValues.java:89-102`；另新增 `MAX_TRUE=30`）。Astra 的 LV–UHV 链在 1.21 无需改数值 |
| Bedrock 矿脉/流体 | `BedrockOreVeinSavedData.getOrCreate(ServerLevel)`、`getOreVeinWorldEntry(x,z)`、`MAXIMUM_VEIN_OPERATIONS=100_000`、`BedrockFluidVeinSavedData.getFluidVeinWorldEntry` | **API 面基本一致**（C 实测 `api/data/worldgen/bedrockore/BedrockOreVeinSavedData.java:31-87`）；两处行为差异：① `SavedData.save(CompoundTag, HolderLookup.Provider)` 新签名；② **`getFluidVeinWorldEntry` 标注 `@Nullable`**，未生成矿脉时返回 null |
| 矿脉数据生成 | 7.5.3 世界生成内置 | **7.0.0 起"你必须为矿石/流体矿脉写 datagen"**（官方 breaking change 原文），`BedrockOreDefinition` 改为 `Holder<...>` 注册对象 |
| 机器/配方规模（内容量粗测） | `GTMachines` 141 个 public static、`GTRecipeTypes` 65 个 | C：`GTMachines` **146**、`GTRecipeTypes` **67** → **内容不缩反增**；`LARGE_MINER`、`FUSION_REACTOR`、`FLUID_DRILLING_RIG`、`ENERGY_INPUT_HATCH[]`、`ITEM_IMPORT_BUS/ITEM_EXPORT_BUS/FLUID_IMPORT_HATCH`、`CASING_STEEL_SOLID` 均在 |
| 多方块 part 类 | `common.machine.multiblock.part.{EnergyHatchPartMachine, ItemBusPartMachine, FluidHatchPartMachine, ...}` | **同名同包保留**（C 实测目录一致，含 `ParallelHatch`/`LaserHatch`/`Muffler`） |
| 已知 1.21 侧内容收缩 | — | `7.0.0` 移除了 **Create 集成**；`Machete` 因兼容问题被禁用；**污染（Pollution）默认关闭**（"will be re-enabled after a rework"）；`DualHatches` 计划 8.0.0 弃用、9.0.0 删除 |

**未覆盖**：未逐条比对 7.0.2→8.0.0 的每个机器/材料增删（两版源码各 1.5k/1.8k 文件，未做全量 diff）；7.5.3 与 8.0.0 之间的材料表差异未验证。

---

## ④ 对 Astra 的迁移风险与替代方案

### 4.1 风险分级

| 级别 | 风险 | 依据 |
|---|---|---|
| **P0 阻断** | **1.21 没有 Forge 版**。整个 immersiveastra 必须从 Forge 47.x 迁到 **NeoForge 21.1.x**：`mods.toml→neoforge.mods.toml`、`@Mod` 构造参数、`RegisterCapabilityEvent`、`SimpleChannel→PayloadRegistrar`、mixin 配置、`data/` 目录结构等 | GTCEu README、Modrinth 加载器字段 |
| **P0 阻断** | 若坚持 GTCEu 稳定版 7.0.2，则 **几乎全部 426 处 import 的包名都要改**（见 3.1 B 列） | 7.0.2 源码类清单（1514 文件）实测 |
| **P1 高** | 多方块 pattern API 重写（C）：`LaunchComplexRegistration.java:39-48`、`TelemetryCenter.java:69-76` 的 `FactoryBlockPattern.start/aisle/where/build` 要全面改写为 `MultiblockPatternBuilder.start/slice/where(char, MultiPredicate)`；`controller(blocks(definition.getBlock()))` → `controller(definition)`；`blocks(a).or(blocks(b))` → `blocks(a).and(machines(b))` | 1.21.1 8.0.0 源码 `GTMultiMachines.java:106-122` |
| **P1 高** | 机器字段类型：`.register()` 返回 `MachineEntry<MultiblockMachineDefinition>`，Astra 中 `MultiblockMachineDefinition` 类型的静态字段（`StationMachines.java:27`、`TelemetryCenter.java:65`、`SpaceMining.java:64` 等）需改成 `MachineEntry<...>` 或追加 `.get()` | `MachineEntry.java:13` |
| **P1 高** | GUI 体系换血（C）：LDLib → **ModularUI**（pom 已无 ldlib）。Astra 有 **12 个文件** 使用 `GuiTextures` / `MachineUIFactory` / `IDisplayUIMachine`（`telemetry/TelemetryDashboard.java`、`TelemetryPad.java`、`station/StationServiceModule.java`、`elevator/ElevatorTerminalMachine.java`、`hv/gt/HvGroundMachine.java`、`launch/gt/LaunchComplexMachine.java` 等），`api.gui.GuiTextures` → `common.mui.GTGuiTextures`、`api.gui.factory.MachineUIFactory` → `api.mui.factory.MachineUIFactory`，绘制原语（`IGuiTexture`）整体消失 | 1.21.1 8.0.0 类清单；issue #5734 栈帧 |
| **P2 中** | trait 与 `IMachineBlockEntity`：`SpaceMiningMachine.java` 等若直接实现 `IMachineBlockEntity` 构造/使用，C 中该类被删 | 类清单缺失实测 |
| **P2 中** | `BedrockFluidVeinSavedData.getFluidVeinWorldEntry` 变 `@Nullable`：`mining/MiningVerification.java:144,168` 与 `SpaceMiningMachine.java:92` 在 0,0 区块无矿脉时会 **NPE**；且 1.21 要求自己 datagen 矿脉（`GTOreVeins`） | 8.0.0 源码 `BedrockFluidVeinSavedData.java:85` |
| **P2 中** | **GTCA 2.3.0 / GTNN 1.3.10 在 1.21 完全不存在**。Astra `compat/industry/GtcaCasingMaterials.java`、`AstraIndustryRecipes.java`、`LunarIndustrialRecipes.java`、`elevator/HeavyElevatorModules.java:102-133` 引用的 GTCA/GTNN 材料与机器需移除或自建 | Modrinth 版本表 |
| **P2 中** | 污染链：GT 1.21 默认关闭 pollution，而 GTNN 与项目 `gcyr/mixin/PollutionLegacyGcyrFuelMixin.java` 依赖污染系统 | 7.0.0 changelog |
| **P3 低** | 电压等级 LV–UHV **无需改**（`GTValues` 完全一致）；`PartAbility`、配方能力接口、`GTRegistries`、`GTRegistrate` 均跨版本稳定 | 源码实测 |
| **P3 低** | 1.21 vanilla 侧连带改动：`ResourceLocation.parse`、DataComponents 替代 NBT、物品/方块注册 `DeferredHolder`——Astra 用到 GT 物品栈比较/序列化的地方会连带受影响 | 通用 1.21 迁移知识 |

### 4.2 替代方案对比

| 方案 | 工作量 | 稳定性 | 建议 |
|---|---|---|---|
| **A. 留在 1.20.1 / Forge 47.4.29 + GTCEu 7.5.3（现状）** | 0 | 最高（GT 主线仍在此，7.5.3 正式版，且 8.0.0 也在 1.20.1 先行） | **推荐**。GTCA/GTNN 均只在 1.20.1，Astra 的工业链完整 |
| **B. 迁 1.21.1 + GTCEu 8.0.0-SNAPSHOT（C 面）** | 极高（整包换加载器 + pattern/类型/GUI 重写 + 附属内容自建） | 低：GT 8.0.0 仍是 SNAPSHOT，2026-12-03 尚有"多人模式所有多方块 UI 打不开"的阻断级 bug（#5734），两分支都在 8.0.0-SNAPSHOT 期 | 仅当必须上 1.21 时选此路；且**锁定某一 build**（如 `8.0.0-20261212.121730-158`） |
| **C. 迁 1.21.1 + GTCEu 7.0.2（B 面）** | 高（包名全改）＋ 低（但功能落后 7.5.3 约 9 个月，1.21 侧无正式后续版本） | 中（7.0.2 是正式版，但已 17 个月未更新，且 1.21.1 通道 5 个月无 release） | 不推荐：既付出了迁移成本，又拿不到 7.5.3 的内容与修复 |
| **D. 双端分支**（1.20.1 主线 + 1.21 精简版） | 极高 | — | 只有商业/发行层面需要才考虑 |

### 4.3 若真的迁移，最小改造顺序（供后续组参考，本次未实施）

1. `LaunchComplexRegistration.java:23-29` 的 `GTRegistrate.create` / `registerEventListeners(bus)` → 换成 NeoForge 的 `IEventBus`/`modBus` 语义（API 同名，参数类型变了）。
2. 全局替换包名（按目标分支选 B 或 C 的映射表，见 3.1）。
3. 8 个 `FactoryBlockPattern` 文件改 `MultiblockPatternBuilder`（C）或仅改包名（B）。
4. 12 个 GUI 文件改 `GTGuiTextures` + `api.mui.factory.MachineUIFactory`（C）；或保留 `GuiTextures`（B）。
5. `Notifiable*` / `RecipeLogic` 包名迁移（C）。
6. `MachineEntry<>` 类型收口。
7. 矿脉 NPE 防护 + 自建 bedrock vein datagen。
8. GTCA/GTNN 内容：删除或改为可选依赖（`mods.toml` 的 `mandatory=false` 已在 GTNN 声明为可选，但 Astra 的 `compat/industry/*` 是硬引用）。

---

## 附：本次审计产出的可复现材料

| 文件 | 说明 |
|---|---|
| `.local-cache/1.21-audit/api-1.21.1.txt` | 1.21.1-**7.0.2** 源码类清单（1534 个 .java） |
| `.local-cache/1.21-audit/api-1.21.1-8.0.0.txt` | 1.21.1-**8.0.0-SNAPSHOT(build 158, 2026-12-12)** 源码类清单（1828 个 .java） |
| `.local-cache/1.21-audit/dl/gtceu-1.21.1-sources.jar` | 7.0.2 sources |
| `.local-cache/1.21-audit/dl/gtceu-1.21.1-8.0.0-snap-sources.jar` | 8.0.0-SNAPSHOT sources（今日构建） |
| `.local-cache/1.21-audit/dl/ext/` | 8.0.0-SNAPSHOT 解包源码，供后续组查证具体签名 |
| `.local-cache/1.21-audit/{gtnn.json,gtca.json,gtm121.json}` | Modrinth API 原始版本数据 |

### 跨组一致性说明（供汇总时校正）

1. `10-version-matrix.md:20/42/78` 把 1.21.1 的 GTCEu 快照记为 `7.5.2-SNAPSHOT`，**已过时**：截至 2026-12-12 12:17，`gtceu-1.21.1` 的 `<latest>` 已推进到 **`8.0.0-SNAPSHOT`（build 158）**，7.5.x-SNAPSHOT 只是历史中间态。
2. `07-platform-migration.md:233` 提出的"次选：Forge 1.21.1"对 GT 不成立：GTCEu 官方 README 明确 **MinecraftForge 仅 1.20.1，1.21.1+ 走 NeoForge**，Maven 亦只发布 `gtceu-1.21.1`（NeoForge 依赖链：Registrate MC1.21 / configuration-1.21.1-neoforge / modularui-mc1.21.1）。**GT 这一项不构成选择 Forge 1.21 的理由**，请以本组 3.1/3.2 的 NeoForge 结论为准。

**证据受限声明**：GitHub REST API（releases/branches）与部分 CurseForge 页面在本环境被代理拦截，涉及"分支 commit 频率""PR 合并状态"的结论为间接推断，已在 2.2 标注；7.0.2 与 8.0.0 之间的逐机器/逐材料增删未做全量 diff。
