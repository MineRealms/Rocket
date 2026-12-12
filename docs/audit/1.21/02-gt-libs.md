# 02 GTCEu 内嵌/支撑库与纯 Java 库 1.21 审计（LDLib / Registrate / Configuration / MixinExtras / ModularUI / KFF / Orekit 等）

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计对象：`H:/MinecraftMods/ROCKET`（Forge 1.20.1 / 47.4.29，mod id `immersiveastra`），固定 28 个 JAR 见 `forge-1.20.1-47.4.29-mdk/libs/bundle.json`
- 审计日期：2026-12-12
- 只做调查，**未修改任何项目源码 / 构建脚本**
- 取证方式（本轮实测可用，比上一轮更硬）：
  - `curl` **可用**（`api.modrinth.com`、`repo1.maven.org`、`maven.tterrag.com`、`piston-meta.mojang.com`、`cdn.modrinth.com` 均返回 200）；仅 `cdn.modrinth.com` 大文件（>8 MB）反复超时
  - `WebSearch` 可用；`WebFetch` 未使用
  - **直接下载并解剖 1.21.1 的实际 JAR**（LDLib、Configuration、GTCEu 源码包），用 `javap` 做逐类 API 差分——这是本报告置信度最高的证据层
- 证据等级：`[实测jar]` = 本轮下载并在本地解析的官方发布物；`[官方API]` = Modrinth v2 / Maven Central / Mojang piston-meta 结构化数据；`[官方公告]` = Orekit/NeoForge/KFF 官方页面；`[三方]` = 镜像、聚合站、fork
- 术语：「1.21」检索口径含 `1.21` 与 `1.21.1`；加载器分别标注 Forge / NeoForge

---

## ① 结论速览

| # | 库 | 1.20.1 实际版本（本地证据） | 1.21 同等实现 | 缺失 | API 差异 | 置信度 |
|---|---|---|---|---|---|---|
| 1 | **LDLib（1.x 线）** | `ldlib-forge-1.20.1-1.0.40.b`（GTCEu 7.5.3 jarjar 内嵌 + 独立 jar） | ✅ `mc1.21.1-1.0.41-neoforge`（2025-11-21，**仅 NeoForge**） | 无（但**无 Forge 1.21.1 构建**） | **包路径 `utils` → `math`**；全部 widget/工厂方法 `FriendlyByteBuf` → `RegistryFriendlyByteBuf`；`HeldItemUIFactory.IHeldItemUIHolder` 被删除（并入 `IUIHolder.ItemUI`）；`ProgressTexture.setUIResource` 移除；`ManagedFieldHolder` 变 `final`、`syncdata.field.RPCMethodMeta` → `syncdata.rpc.RPCMethodMeta` | **高**（实测 1.0.41 jar + javap 差分） |
| 2 | **LDLib（2.x 线）** | —（不存在） | ⚠️ `mc1.21.1-2.2.49-neoforge`（2026-12-05） | — | **整体重写**：根包 `com.lowdragmc.lowdraglib` → **`com.lowdragmc.lowdraglib2`**；`gui.modular.ModularUI` → `gui.ui.ModularUI`；`IUIHolder` → `gui.holder.IModularUIHolder`；`HeldItemUIFactory` → `gui.factory.HeldItemUIMenuType`；`com.lowdragmc.lowdraglib.*` 旧包**完全不存在** | **高**（实测 2.2.49 jar 类清单） |
| 3 | **Registrate** | `Registrate-MC1.20-1.3.11`（GTCEu jarjar 内嵌） | ⚠️ **官方无 1.21**：`maven.tterrag.com` 最高 `MC1.20-1.3.11`；第三方 fork「Registrate Me」`1.0.1` 有 NeoForge 1.21.1（2026-03-04） | **官方缺失**（需 fork 或改用原生 `DeferredRegister`） | 包名 `com.tterrag.registrate.*` 在 fork 内保持不变；GTCEu 1.21.1 仍在用该包名 | 高 |
| 4 | **Configuration（dev.toma）** | `configuration-forge-1.20.1-2.2.0`（GTCEu 内嵌）＋独立 mod `3.1.0`（bundle 内） | ✅ `3.1.1`（2025-07-17，**Forge / NeoForge / Fabric 三平台 1.21/1.21.1 均有**）；后续 `4.x` 对应 1.21.8+ | 无 | **包名与类名全部不变**（实测 class 路径一致） | **高**（实测 1.21.1 jar） |
| 5 | **MixinExtras** | `mixinextras-forge` `0.3.5`（LDLib / Embeddium 内嵌）、`0.5.3`（GTCEu 内嵌）、`0.5.5`（ModularUI 内嵌） | ✅ **NeoForge 20.2.84+ 起自带**；21.1.142 依赖 `mixinextras-neoforge 0.4.1`，21.1.195 起升 `0.5.0`；最新 `0.5.5` | 无 | Forge 侧仍需自备 `mixinextras-forge` 并 JarJar；Forge ↔ NeoForge **artifact 不同名**（`-forge` / `-neoforge`）；NeoForge 21.1 的 `sponge-mixin` 为 `0.15.2+mixin.0.8.7` | 高 |
| 6 | **ModularUI（brachy / CleanroomMC）** | `modularui-mc1.20.1-3.3.1-SNAPSHOT`（GCYR 声明 `versionRange="[3,)"`） | ❌ **无公开 1.21 发布**（Modrinth/CurseForge 只有 1.20.1 / 1.12.2 / 1.7.10；`maven.cleanroommc.com` 顶到 `3.1.6`） | **缺失（公开发布层）**；但 **GTCEu 8.0.0-SNAPSHOT(1.21.1) 已把 ModularUI 内置并以新包 `brachy.modularui` 使用** | 1.20.1 `com.cleanroommc.modularui` → 新版 `brachy.modularui`（重写式迁移） | 中（缺失=高置信；`brachy.modularui` 发布坐标未核实） |
| 7 | **KotlinForForge** | `kotlinforforge-4.20.0`（GTNN 1.3.10 jarjar 内嵌） | ✅ `5.13.0`（2026-11-16，覆盖 1.20.6–1.21.8，**Forge + NeoForge**）；`6.x` 对应 1.21.9+ | 无 | artifact 随加载器分叉（`kotlinforforge` / `kotlinforforge-neoforge`）；Kotlin 语言版本由 1.9.x 线升到 2.x 线（KFF 4.6.0=Kotlin 1.9.20；1.21 文档示例用 Kotlin 2.2.20） | 高（具体 Kotlin 版本号未逐版核对） |
| 8 | **Orekit** | `12.2.1`（`build.gradle:120`，JarJar 入成品） | ✅ **12.2.1 可直接继续用**（纯 Java，与 MC 版本无关）；13.0/14.0 存在但有破坏性变更 | 无 | 13.0 依赖 **Hipparchus 4.0.1**（现用 3.1）；官方 upgrade guide 列 30+ 破坏点，直接影响本项目：`{Field}Orbit` 强制含 rates、`SpacecraftState` 移除链式 getter、`NumericalPropagator` 默认 `PositionAngleType` 改 `ECCENTRIC`、`AdditionalStateProvider` → `AdditionalDataProvider` | 高 |
| 9 | **EvalEx** | `3.6.0`（ModularUI 内嵌） | ✅ `3.8.0`（Maven 最新，纯 Java，Java 11 字节码） | 无 | 随 ModularUI 走，非本项目直接调用 | 高 |
| 10 | **jbullet / vecmath / stack-alloc** | `jbullet 1.0.3` / `vecmath 1.5.2` / `stack-alloc 1.0.2`（assimploader jarjar 内嵌） | ✅ **不受 MC 版本影响**（Java 5/6/7 字节码，Java 21 兼容） | 无 | 无 | 高 |
| 11 | **lwjgl-assimp** | `3.3.1`（assimploader 内嵌，含自带 natives） | ⚠️ 必须升 **`3.3.3`** | 版本错配（不是缺失） | MC 1.20.1 = LWJGL **3.3.1**；MC 1.21.1 = LWJGL **3.3.3**（Mojang 清单实测） | **高** |
| 12 | **mezz_config** | `net.mezzdev.config:mezz_config-1.20.1-forge:0.6.10`（JEI 15.74.0.234 内嵌） | ✅ 随 **JEI 19.x（1.21.1）** 的新构建走 | 无（JEI 在，它就在） | artifact 名带 MC/加载器后缀，代码本身与 MC 解耦 | 高 |

**三条跨条目硬结论**

1. **GTCEu 的 1.21 线只有 NeoForge 构建**：Modrinth `gregtechceu-modern` 全部 `1.21`/`1.21.1` 版本的 `loaders` 均为 `["neoforge"]`。若坚持 Forge 1.21.1，GTCEu 侧链断，Astra 的 `MultiblockControllerMachine`、`GuiTextures` 等基类无从继承。（与第 10 组结论一致）
2. **LDLib 存在「1.x 保守线」与「2.x 重写线」双轨**，这是本项目最关键的可选路径：留在 1.x 可保住 Astra 现有 36 处 import 的**大部分**，跳到 2.x 等于重写全部 UI。
3. **GTCEu 自身在 8.0.0-SNAPSHOT 已弃用 LDLib，改用 `brachy.modularui`**（见 ②.5 证据）。Astra 的 UI 代码与 GTCEu 版本强耦合：pin 7.0.2 → 跟 LDLib 1.x；上 8.0 → 必须改 ModularUI。

---

## ② 逐项证据（URL + 日期）

### 1. LDLib

**1.20.1 侧（本地实测）**

- `libs/gtceu-1.20.1-7.5.3.jar!/META-INF/mods.toml`：`modId="ldlib"` / `mandatory=true` / `embedded=true` / `versionRange="[1.0.40.b,)"` / `ordering="AFTER"` —— 即「Astra 必须 ≥ 1.0.40.b」的来源
- `libs/gtceu-1.20.1-7.5.3.jar!/META-INF/jarjar/metadata.json`：`com.lowdragmc.ldlib:ldlib-forge-1.20.1` → `META-INF/jarjar/ldlib-forge-1.20.1-1.0.40.b.jar`
- `libs/ldlib-forge-1.20.1-1.0.40.b.jar` 自带 `META-INF/jars/mixinextras-forge-0.3.5.jar`（注意是旧 `META-INF/jars/` 布局，非 `jarjar/`）
- Astra 侧 **36 处** `com.lowdragmc.lowdraglib.*` import（`grep -c` 实测），分布于 **11 个文件**（`elevator/` 2、`hv/gt/` 1、`launch/gt/` 1、`mining/` 2、`station/` 2、`telemetry/` 3）

**1.21 侧（下载实测）**

| 事实 | 证据 |
|---|---|
| 1.21/1.21.1 共 97 个 LDLib 版本；**全部 `neoforge`，无一个 `forge`** | `https://api.modrinth.com/v2/project/B1CBVXHX/version`（本轮拉取，2026-12-12） |
| 1.x 线在 1.21.1 一直更新到 `mc1.21.1-1.0.41-neoforge`（2025-11-21），1.20.1 线到 `mc1.20.1-1.0.52.a-forge`（2026-09-07） | 同上 |
| 2.x 线 1.21.1 最新 `mc1.21.1-2.2.49-neoforge`（2026-12-05），文件名 `ldlib2-neoforge-1.21.1-2.2.49-all.jar` | `https://cdn.modrinth.com/data/B1CBVXHX/versions/P6iLlWAD/ldlib2-neoforge-1.21.1-2.2.49-all.jar` `[实测jar]` |
| **1.0.41（1.21.1）仍保留旧包**：`com/lowdragmc/lowdraglib/gui/modular/ModularUI.class`、`IUIHolder.class`、`gui/factory/HeldItemUIFactory.class`、`gui/widget/{ButtonWidget,ComponentPanelWidget}.class`、`gui/texture/{ProgressTexture,ColorRectTexture,TextTexture}.class`、`syncdata/annotation/{Persisted,DescSynced}.class`、`syncdata/field/ManagedFieldHolder.class` 全部存在 | `ldlib-neoforge-1.21.1-1.0.41.jar`（2 625 884 B，2025-11-21 编译）`[实测jar]` |
| **2.2.49（1.21.1）彻底换包**：`com/lowdragmc/lowdraglib*` 一个类都没有；根包为 `com/lowdragmc/lowdraglib2`（gui 549 / syncdata 118 / nodegraphtookit 304 个 class）；`gui/editor/...` 内只有 `ModularUIPreview` | 同上 `[实测jar]` |
| 2.x 的内嵌库：`dev.vfyjxf:taffy:1.1.5`、`org.appliedenergistics.yoga:yoga:1.0.0`、`org.jetbrains.kotlin:kotlin-stdlib:2.1.20`（LDLib 2 自身开始依赖 Kotlin） | 2.2.49 jar 的 `META-INF/jarjar/metadata.json` `[实测jar]` |

**javap 逐类差分（1.0.40.b → 1.0.41，Astra 实际用到的类）** `[实测jar]`

| 类 | 差异 | 对 Astra 的影响 |
|---|---|---|
| `gui.modular.IUIHolder` | **无差异** | 无 |
| `gui.modular.ModularUI` | 仅 `(utils.Size, IUIHolder, Player)` → `(math.Size, ...)`；`(int,int,IUIHolder,Player)`、`(WidgetGroup,...)`、`(IUIHolder,Player)` 三个构造器**均保留** | Astra 用 `(int,int,...)`，无影响 |
| `gui.factory.HeldItemUIFactory` | `readHolderFromSyncData` / `writeHolderToSyncData` 形参 `FriendlyByteBuf` → `RegistryFriendlyByteBuf`；`openUI(ServerPlayer, InteractionHand)` 保留 | 不覆写则无影响 |
| `HeldItemUIFactory$IHeldItemUIHolder` | **1.21.1 已删除**（1.21.1 提供 `IUIHolder$ItemUI`，方法签名 `createUI(Player, HeldItemHolder)` 相同） | **必须改 implements** |
| `gui.widget.ComponentPanelWidget` | `handleClientAction` / `readInitialData` / `readUpdateInfo` / `writeInitialData` 形参 `FriendlyByteBuf` → `RegistryFriendlyByteBuf` | 只在覆写时受影响 |
| `gui.widget.ButtonWidget` | 同上；`gui.editor.configurator.IConfigurableWidget` → `editor.configurator.IConfigurableWidget`；`setButtonTexture(IGuiTexture...)` 保留 | 无 |
| `gui.texture.TextTexture` / `ColorRectTexture` | **无差异** | 无 |
| `gui.texture.ProgressTexture` | 移除 `setUIResource(Resource<IGuiTexture>)`，其余不变 | Astra 未用该方法 → 无 |
| `syncdata.field.ManagedFieldHolder` | 变 `final`；`getRpcMethodMap()` 的 `syncdata.field.RPCMethodMeta` → `syncdata.rpc.RPCMethodMeta` | 构造器 `(Class, ManagedFieldHolder...)` 保留 → 无 |
| `gui.widget.Widget` / `WidgetGroup` | `utils.Position/Size` → `math.Position/Size`；`writeClientAction/writeUpdateInfo` 的 `Consumer<FriendlyByteBuf>` → `Consumer<RegistryFriendlyByteBuf>`；`setBackground(IGuiTexture...)` / `addWidget(...)` / `setSelfPosition(int,int)` / `setSize(...)` 全部保留 | 只要不 import `lowdraglib.utils.*` 即无影响（Astra 实测未用） |

### 2. Registrate

| 事实 | 证据 |
|---|---|
| 官方 `maven.tterrag.com` 的 `com.tterrag.registrate:Registrate` **最后一个版本是 `MC1.20-1.3.11`**，其后无 1.21 | `https://maven.tterrag.com/com/tterrag/registrate/Registrate/maven-metadata.xml`（本轮拉取，2026-12-12）`[官方API]` |
| 1.20.1 项目用的就是 `Registrate-MC1.20-1.3.11`，由 GTCEu jarjar 内嵌 | `libs/gtceu-1.20.1-7.5.3.jar!/META-INF/jarjar/metadata.json` `[实测jar]` |
| 第三方 fork「Registrate Me」提供 **NeoForge 1.21.1 / 1.21.8**（`regme-1.0.1-neoforge-1.21.1.jar`，2026-03-04）与 Forge 1.20.1 | `https://api.modrinth.com/v2/project/Eph06Y6U/version` `[官方API]`；`https://modrinth.com/mod/registrate-me` |
| **GTCEu 1.21.1（7.0.2）源码仍大量 import `com.tterrag.registrate.*`**：`ProviderType` 11、`NonNullBiConsumer` 10、`RegistrateLangProvider` 10、`ItemEntry` 8、`BlockEntry` 8、`AbstractRegistrate` 7 | `dl/gtceu-1.21.1-sources.jar`（Manifest: `Implementation-Version: 7.0.2`，`Implementation-Title: gtceu-1.21.1`，2025-07-20）`[实测jar]` |
| GTCEu 取得 1.21.1 版 Registrate 的坐标/来源仓库 | **未找到证据**（`maven.gtceu.com` 路径全 404，GitHub raw 抽样失败） |
| Dungeon/其他替代：NeoForge 原生 `DeferredRegister` / `DeferredHolder` | 与第 07 组结论一致：1.20.2 起官方注册重做，`RegistryObject` → `DeferredHolder`。Astra 只用 `ItemEntry` 作**类型**，换注册方式是可控工作量 |

### 3. Configuration（`dev.toma.configuration`）

| 事实 | 证据 |
|---|---|
| 1.20.1：GTCEu jarjar 内嵌 `configuration-forge-1.20.1-2.2.0`，`mods.toml` 声明 `versionRange="[2.2.0,"` `embedded=true`；bundle 另有独立 `configuration-1.20.1-3.1.0-forge.jar` | `libs/` 本地解包 `[实测jar]` |
| 1.20.1 最新 `3.1.1+1.20.1`（2026-11-03） | `https://api.modrinth.com/v2/project/3WjjSM5O/version` `[官方API]` |
| **1.21/1.21.1 有 `3.1.1`（2025-07-17），Forge / NeoForge / Fabric 三份都在** | 同上；具体 `configuration-forge-1.21.1-3.1.1.jar` / `configuration-neoforge-1.21.1-3.1.1.jar` |
| **API 零变化**：1.21.1 Forge 包内 `dev/toma/configuration/config/Config.class`、`Configurable.class`、`config/format/ConfigFormats.class`、`dev/toma/configuration/Configuration.class` 路径与 1.20.1 完全一致 | 下载 `configuration-forge-1.21.1-3.1.1.jar`（422 854 B）解包 `[实测jar]` |
| 未被弃用：`4.0.x`（1.21.8+）、`4.1.0`（1.21.9/1.21.10/1.21.11，2025-12-12）持续发版 | `https://api.modrinth.com/v2/project/3WjjSM5O/version` |
| GTCEu 1.21.1 仍 import `dev.toma.configuration.{Configuration, config.Config, config.Configurable, config.format.ConfigFormats, config.value.*}` | `dl/gtceu-1.21.1-sources.jar`（`com/gregtechceu/gtceu/config/ConfigHolder.java`）`[实测jar]` |

> 附注：bundle 里的 3.1.0 与 GTCEu 内嵌的 2.2.0 是**同一 mod 的两个副本**（GTCEu `embedded=true` 让 JarJar 复用外部更高版本）。1.21.1 上同样要保证外部 `configuration` ≥ GTCEu 内嵌版本，否则会出现两份 `dev.toma.configuration` 类冲突。

### 4. MixinExtras

| 事实 | 证据 |
|---|---|
| 1.20.1 现状：`0.3.5`（LDLib、Embeddium）、`0.5.3`（GTCEu）、`0.5.5`（ModularUI）三个版本并存，靠 JarJar 版本仲裁 | 各 jar 的 `META-INF/jarjar/metadata.json` / `META-INF/jars/` `[实测jar]` |
| **NeoForge 20.2.84+ 已自带 MixinExtras**，不需自行打包 | `https://github.com/LlamaLad7/MixinExtras` README（Setup 段）`[官方]` |
| NeoForge `21.1.142` 的 compile 依赖为 `io.github.llamalad7:mixinextras-neoforge:0.4.1`（可升 0.5.5） | `https://mvnrepository.com/artifact/net.neoforged/neoforge/21.1.142/dependencies` `[三方聚合，但与 Maven 一致]` |
| NeoForge 1.21.1 在 **21.1.195（2025-07-29）** 把 mixinextras 从 `0.4.1` 升到 `0.5.0` | `https://github.com/neoforged/NeoForge/pull/2529` `[官方仓库]` |
| NeoForge 21.x 的 Mixin 实现是 `net.fabricmc:sponge-mixin:0.15.2+mixin.0.8.7`（即 Fabric Mixin，仍兼容 Mixin 0.8.x 注解与语义） | `https://mvnrepository.com/artifact/net.neoforged/neoforge/21.4.57-beta/dependencies` `[三方聚合]`；NeoForge 20.4 引入 Fabric Mixin 见 `https://neoforged.net/news/21.0release` `[官方]` |
| MixinExtras 最新 `0.5.5`；`0.5.0` 引入 Expressions 注入点，`@ModifyExpressionValue`/`@WrapOperation` 能力大幅扩展 | `https://libraries.io/maven/io.github.llamalad7:mixinextras-common` 版本列表 + PR #2529 正文 `[三方/官方]` |
| Forge 侧仍需 `mixinextras-forge` 并自行 JarJar（NeoForge 才内置） | MixinExtras README「Forge 1.18.2+ with ForgeGradle」段 `[官方]` |

> 结论：**Astra 自己不写 MixinExtras 注解的话，这一项零成本**——1.21.1 NeoForge 由平台提供；只需删掉自己 JarJar 的 `mixinextras-forge`（若为 Forge 1.21.1 则相反，仍需自带）。

### 5. ModularUI（+ EvalEx）

| 事实 | 证据 |
|---|---|
| 1.20.1：`modularui-mc1.20.1-3.3.1-SNAPSHOT`，内嵌 `EvalEx-3.6.0` + `mixinextras-forge-0.5.5`；bundle 中 `scope=runtime` 的根依赖 | `libs/modularui-mc1.20.1-3.3.1-SNAPSHOT.jar!/META-INF/jarjar/metadata.json` `[实测jar]` |
| 谁需要它：**GCYR**，不是 Astra。`gcyr-...jar!/META-INF/mods.toml` → `modId="modularui"` / `mandatory=true` / `versionRange="[3,)"` | 本地解包 `[实测jar]`；Astra 源码 `grep cleanroommc` **0 命中** |
| 公开发布只到 1.20.1：Modrinth 项目仅 `1.20.1 / 1.12.2 / 1.7.10`；CurseForge 同（最新 `ModularUI 3.3.1 - mc1.20.1`，2026-06-29） | `https://api.modrinth.com/v2/project/Ecvd12QC/version`；`https://www.curseforge.com/minecraft/mc-mods/modularui/files` `[官方API/页面]` |
| `maven.cleanroommc.com/com/cleanroommc/modularui` 最高 `3.1.6`（2026-04-15），无 1.21 | `https://maven.cleanroommc.com/com/cleanroommc/modularui/maven-metadata.xml` `[官方API]` |
| 官方历史（关键）：**2025-07-01 GTCEu 与作者开始把 ModularUI 移植进 GTCEu 的 1.20 分支；2026-02-05 从 GTCEu 抽出做成独立库**（新仓库 `brachy84/ModularUI-Modern`） | ModularUI README「History」段 `https://modrinth.com/mod/modularui`、`https://github.com/brachy84/ModularUI-Modern` `[官方]` |
| **实测：GTCEu `8.0.0-SNAPSHOT`（1.21.1）源码 0 处 `com.lowdragmc.*`，改用 `brachy.modularui.*`**（`widgets` 294 次、`value` 272 次 import） | `dl/gtceu-1.21.1-8.0.0-snap-sources.jar`（1828 个 .java）`[实测jar]` |
| 对照：GTCEu **7.0.2**（1.21.1）源码仍是 `com.lowdragmc.lowdraglib.*`（`ModularUI` 37 次、`ManagedFieldHolder` 120 次） | `dl/gtceu-1.21.1-sources.jar` `[实测jar]` |
| `brachy.modularui` 的 Maven 发布坐标 | **未找到证据**（`maven.cleanroommc.com/brachy/...` 404/超时） |
| EvalEx 最新 `3.8.0`（Maven，lastUpdated 2026-10-17），3.6.0 为 Java 11 字节码 | `https://repo1.maven.org/maven2/com/ezylang/EvalEx/maven-metadata.xml` `[官方API]` + 本地字节码 55 `[实测jar]` |

### 6. KotlinForForge

| 事实 | 证据 |
|---|---|
| 1.20.1：GTNN 1.3.10 jarjar 内嵌 `kotlinforforge-4.20.0`（`FMLModType: LIBRARY`，`Automatic-Module-Name: thedarkcolour.kotlinforforge`） | `libs/gtnn-1.3.10.jar!/META-INF/jarjar/kotlinforforge-4.20.0.jar` `[实测jar]` |
| 1.21.1 → **`5.13.0`**（2026-11-16），覆盖 1.20.6–1.21.8，`forge` + `neoforge` 双份；`6.x` 从 1.21.9 起 | `https://api.modrinth.com/v2/project/kotlin-for-forge/version`（1.21.1 → 5.13.0）`[官方API]`；`https://modrinth.com/mod/kotlin-for-forge/versions?l=forge` |
| 4.x / 5.x / 6.x 与 MC 段位对齐：4.x=1.19.3–1.20.4，5.x=1.20.6–1.21.8，6.x=1.21.9+ | `https://mcreference.com/mods/kotlin-for-forge-curseforge/versions` `[三方]` |
| Kotlin 版本演进：4.6.0 → Kotlin 1.9.20；1.21 文档示例用 Kotlin Gradle plugin `2.2.20` | `https://github.com/thedarkcolour/KotlinForForge/blob/6.x/changelog.md`、仓库 README `[官方]` |
| NeoForge 1.21+ 的 Forge 变体：README 明确「FORGE (1.21+ ONLY) NOT IMPLEMENTED YET」，而 Modrinth 元数据仍标 `forge` | 同上（**矛盾点，标注为待核实**） |
| KFF 5.13.0 内置 Kotlin 精确版本 | **未找到证据**（官方 DEPENDENCY CHART 未取到；7.0 MB jar 下载超时） |

> 对本项目的意义：Astra 是纯 Java，KotlinForForge 只来自 GTNN。**只要 GTNN 换成 1.21.1 版**，KFF 由它带；若放弃 GTNN，KFF 整项消失。

### 7. Orekit（+ Hipparchus）

| 事实 | 证据 |
|---|---|
| 本项目声明：`spaceDynamics 'org.orekit:orekit:12.2.1'`（`implementation.extendsFrom(spaceDynamics)`），并 JarJar 进成品 | `forge-1.20.1-47.4.29-mdk/build.gradle:120`、`:81-83` `[本地]` |
| 成品实际内嵌 `orekit-12.2.1.jar` + `hipparchus-{core,filtering,fitting,geometry,ode,optim,stat}-3.1.jar` 共 8 个 | `build/libs/immersiveastra-1.0.0.jar!/META-INF/jarjar/*` `[实测jar]` |
| Astra 用到 23 个 Orekit 类（`orbits` / `propagation(.analytical|.numerical)` / `forces.radiation|.maneuvers` / `frames` / `time` / `bodies` / `data` / `attitudes` / `utils`）＋ 7 个 Hipparchus 类（`geometry.euclidean.threed.Vector3D`、`ode`、`ode.nonstiff`）；两类 import 合计 43 行 | `grep -rh "^import org.orekit\.\|^import org.hipparchus\."` 实测 `[本地]` |
| **纯 Java，与 MC 版本无关**：Hipparchus 3.1 字节码 major=52（Java 8），Orekit 12.x 同为 Java 8 目标 → Java 21 运行无碍 | 字节码实测 `[实测jar]` |
| Orekit 版本线：`12.2.1`（2024-12-18 补丁）、`13.0`（2025-04-14）、`13.0.x`…`13.1.10`、`14.0`（最新，metadata lastUpdated 2026-12-09） | `https://repo1.maven.org/maven2/org/orekit/orekit/maven-metadata.xml` `[官方API]` |
| Orekit 13.0 **依赖 Hipparchus 4.0.1**（现为 3.1），是 major release | `https://orekit.org/news/2025/04/10/orekit-13.0-released.html` `[官方公告]` |
| 官方 12→13 升级指南列 40+ 破坏点，与本项目直接相关的：`{Field}Orbit always containing rates`、`removed orbit-related chained getters in (Field)SpacecraftState`、`switched default PositionAngleType in (Field)NumericalPropagator to ECCENTRIC`、`replaced AdditionalStateProvider by AdditionalDataProvider`、`AdaptableInterval` 新方向参数、`getPropagators → getPropagatorsMap`、`removal of PropagatorBuilder copy` | `https://www.orekit.org/static/upgrades/12-to-13.html` `[官方]` |

### 8. 纯 Java 杂项与原生库

| 库 | 1.20.1 事实 | 1.21 判定 | 证据 |
|---|---|---|---|
| `jbullet 1.0.3` | assimploader jarjar 内嵌；字节码 major=49（Java 5） | 不受 MC 影响；Java 21 兼容 | `libs/assimploader-1.20.1-1.0.0-forge.jar!/META-INF/jarjar/jbullet-1.0.3.jar` `[实测jar]` |
| `vecmath 1.5.2` | 同上；major=50（Java 6）；另有 `META-INF/third-party-sources/vecmath-1.5.2-sources.jar` 与 GPL2+CP 例外声明 | 不受 MC 影响 | 同上 |
| `stack-alloc 1.0.2` | 同上；`cz/advel/stack/*`，major=51（Java 7） | 不受 MC 影响 | 同上 |
| `lwjgl-assimp 3.3.1` | 同上；multi-release jar（`META-INF/versions/9/module-info.class`，major=53）；assimploader 自带 `windows/x64/org/...`、`linux/arm64/org/...` 等**平台 native 目录** | **必须随 MC 升到 3.3.3**：MC 1.20.1 = LWJGL `3.3.1`，MC 1.21.1 = LWJGL `3.3.3` | Mojang 清单：`https://piston-meta.mojang.com/v1/packages/da2429a8f122eb71e48cf7f70a996536fba55088/1.20.1.json`（`org.lwjgl:lwjgl:3.3.1`）、`https://piston-meta.mojang.com/v1/packages/c3450e3aea95635510c29b470bb2b720023876e5/1.21.1.json`（`org.lwjgl:lwjgl:3.3.3`、`lwjgl-freetype/glfw/openal/opengl/stb:3.3.3`）`[官方API]` |
| `mezz_config 0.6.10` | JEI `15.74.0.234` 的 `META-INF/jarjar/metadata.json`：`net.mezzdev.config:mezz_config-1.20.1-forge:0.6.10` | 随 JEI 19.x（1.21.1）更新；无独立维护需求 | `libs/jei-1.20.1-forge-15.74.0.234.jar` `[实测jar]` |

> Java 平台基线（顺带钉死）：1.20.1 = `java-runtime-gamma` **majorVersion 17**；1.21.1 = `java-runtime-delta` **majorVersion 21**（Mojang 清单同源）。所有内嵌纯 Java 库的字节码 ≤ 55，Java 21 下均可加载。

---

## ③ Astra 实际调用点的风险（结合源码 import）

### 3.1 LDLib（36 处 import，11 个文件）

| 调用点 | 代码 | 1.0.41（1.21.1）风险 | 2.x（lowdraglib2）风险 |
|---|---|---|---|
| `telemetry/TelemetryDashboard.java:5` | `import ...gui.modular.IUIHolder;` | 无变化 | 需改 `gui.holder.IModularUIHolder` |
| `TelemetryDashboard.java:61` | `new ModularUI(WIDTH, 202, holder, player).background(new ColorRectTexture(...)).widget(panel)` | `(int,int,IUIHolder,Player)` 构造器保留、`setBackground`/`widget` 保留 → 编译通过 | 构造与链式 API 全变 |
| `telemetry/TelemetryPad.java:19` | `implements HeldItemUIFactory.IHeldItemUIHolder` | **编译失败**：该接口 1.21.1 已删除 → 改 `implements IUIHolder.ItemUI` | 需改 `HeldItemUIMenuType.HeldItemUIHolder` 体系 |
| `TelemetryPad.java:60` | `HeldItemUIFactory.INSTANCE.openUI(server, hand)` | 保留 | 换 `HeldItemUIMenuType` |
| `TelemetryPad.java:73` | `createUI(Player, HeldItemUIFactory.HeldItemHolder)` | 保留（`IUIHolder$ItemUI` 同签名） | 换包 |
| `hv/gt/HvGroundMachine.java:37` | `new ManagedFieldHolder(HvGroundMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER)` | 构造器保留；注意 `MultiblockControllerMachine.MANAGED_FIELD_HOLDER` 来自 **GTCEu**，其存在性取决于 GTCEu 版本 | 换包 |
| `HvGroundMachine.java:408` | `new ModularUI(322, ..., this, player).background(GuiTextures.BACKGROUND).widget(screen)` | `GuiTextures` 是 GTCEu 类，非 LDLib → 只需 GTCEu 版本对齐 | 同左 |
| `elevator/ElevatorTerminalMachine.java`、`station/StationMachine.java`、`mining/SpaceMiningMachine.java`、`telemetry/TelemetryCenterMachine.java`、`launch/gt/LaunchComplexMachine.java` | `@Persisted` / `@DescSynced` / `ManagedFieldHolder` / `ProgressTexture` / `TextTexture` / `widget.*` | 全部类与构造保留，**零改动**（前提：不覆写 `handleClientAction`/`writeUpdateInfo` 等 `FriendlyByteBuf` 方法） | 需改包名（`syncdata.annotation.*` 仍在 `lowdraglib2.syncdata`，但 UI 全变） |
| `launch/gt/LaunchComplexMachine.java` | `import ...gui.texture.*`（通配） | `ProgressTexture.setUIResource` 移除不影响；若用到 `gui.editor.*` 需注意 `gui.editor` → `editor` | 全变 |

**量化结论**

- 走 **LDLib 1.0.41**：36 处 import 中 **35 处可直接复用**，仅 `TelemetryPad.java:19` 的 `IHeldItemUIHolder` 需改（1 处、1 行 + 1 个 import）。若再进一步，`gui.factory.HeldItemUIFactory`（`:6`）也需随接口一起调整，合计 **2 个文件、≤4 行**。
- 走 **LDLib 2.x**：36 处 import 全废，`ModularUI` 的构造/链式写法、`Widget/WidgetGroup` 语义都要重学 → 等价于重写 Astra 全部 11 个文件里的 GUI 界面。

### 3.2 Registrate

- `elevator/HeavyElevatorModules.java:30`、`station/gt/StationModuleRecipes.java:18`：`import com.tterrag.registrate.util.entry.ItemEntry;`
- 只把 `ItemEntry` 当**类型**用（读取 GTCEu 注册的方块/物品），没有 `Registrate` 实例、没有 datagen 调用 → **迁移成本极低**：
  - 若 1.21.1 生态用「Registrate Me」fork（保留 `com.tterrag.registrate` 包名）→ 零改动；
  - 若改用 NeoForge 原生注册 → 把 `ItemEntry<X>` 换成 `DeferredItem<X>` / `Supplier<X>`，2 处。
- 风险点不在 Astra，而在 **GTCEu 自己**：GTCEu 7.0.2(1.21.1) 深度使用 `AbstractRegistrate`/`ProviderType`，它必须自备 fork；如果 GTCEu 8.0 改成原生注册（与它同时弃用 LDLib 的动作一致），Astra 的 `ItemEntry` 就会跟着断。

### 3.3 Configuration

- Astra 源码 **0 处** `dev.toma.configuration` import（`grep` 空）→ 只在 GCYR / GTCEu 内部使用。
- 风险仅剩「同一 mod 两份副本」的类冲突：1.21.1 上必须保证外部 `configuration` ≥ GTCEu 内嵌版本（1.20.1 时是外部 3.1.0 > 内嵌 2.2.0）。`3.1.1` 是 1.21.1 的合适选择。

### 3.4 MixinExtras / KFF / ModularUI

- **MixinExtras**：Astra 无 `@WrapOperation`/`@ModifyExpressionValue` 等注解（`grep io.github.llamalad7` 0 命中）→ 1.21.1 NeoForge 上由平台注入，**Astra 侧零工作量**；Forge 1.21.1 上仍要自带 `mixinextras-forge`（否则 GTCEu/Embeddium 的内嵌版本可能与之打架）。
- **KFF**：Astra 无 Kotlin 代码，仅 GTNN 需要；GTNN 若留在 1.20.1 → KFF 整项消失，但 GTNN 的功能也随之消失。
- **ModularUI**：Astra 不直接用（0 命中），**GCYR 硬依赖** `[3,)`。1.21.1 上若不解决 ModularUI，GCYR 起不来，Astra 的 `gtceu` 机器注册链也会连带失败（GCYR 提供 `gcyr` 的 GT 机器/材料）。这是本组识别出的**隐性阻断点**。

### 3.5 Orekit

- `core/celestial/CelestialEngine.java:16` `PositionAngleType`；`:216` `new KeplerianOrbit(a, e, i, pa, raan, o.meanAnomaly(), PositionAngleType.MEAN, assumedFrame, AbsoluteDate.J2000_EPOCH, o.centralMu())` —— **10 参构造器**。
- Orekit 13 的 `{Field}Orbit always containing rates` 会动这个构造器的家族（含 rates 的新重载/签名调整），`NumericalPropagator` 默认 `PositionAngleType` 也从 TRUE 改 ECCENTRIC，会**静默改变现有轨道解算结果**（本项目有 `verifyCelestial`/`verifyHvFlights` 断言，可能直接红）。
- `SpacecraftState` 链式 getter 移除：本项目仅用 `state.getPosition(`（1 处）与 `orbit.getDate(`，`getPosition()` 属于 `PVCoordinatesProvider` 接口，预计保留，但需升级时逐个复核。
- 结论：**留在 12.2.1**。它没有 MC 耦合，Java 21 无碍；升级到 13/14 是纯收益不足、回归风险高的动作。

### 3.6 原生库

- `lwjgl-assimp 3.3.1` 混在 LWJGL `3.3.3` 运行时里：JNI 描述符不匹配 → `UnsatisfiedLinkError` 或卡死，属**必改项**。且 assimploader 自带 native 目录（`windows/x64/org/lwjgl/assimp/...`），必须整体替换为 3.3.3 的 natives。
- `jbullet`/`vecmath`/`stack-alloc`：assimp 碰撞体链路用，纯 Java，无需动。

---

## ④ 迁移建议

**总原则**：本组 12 项里，**只有 3 项真正需要决策**（LDLib 走 1.x 还是 2.x、Registrate 走 fork 还是原生、ModularUI 怎么办），其余 9 项是「换版本号即完成」。

### P0（阻断级，必须先定）

1. **平台锁定 NeoForge 21.1.x**
   LDLib（1.21.x 全部只有 neoforge）、GTCEu（1.21.x 全部只有 neoforge）、Registrate fork、ModularUI 新版——**没有一项提供 Forge 1.21.1 构建**。走 Forge 1.21.1 等于放弃 GTCEu 全家桶。与第 07 组「推荐 NeoForge 21.1.x」一致。

2. **LDLib 选 1.x 线：`ldlib-neoforge-1.21.1-1.0.41`（或 1.x 最新）**
   - 保住 35/36 处 import；
   - 立即要做的最小改动：
     - `telemetry/TelemetryPad.java:5` 增 `import com.lowdragmc.lowdraglib.gui.modular.IUIHolder;`
     - `TelemetryPad.java:19` `implements HeldItemUIFactory.IHeldItemUIHolder` → `implements IUIHolder.ItemUI`
   - 逐条验收：`gradle compileJava` 通过 + 打开 4 类 GUI（TelemetryDashboard / TelemetryPad / HvGroundMachine / LaunchComplexMachine）无崩。
   - **前提约束**：所选 GTCEu 1.21.1 版本必须同样在 1.x 线。已实测：GTCEu **7.0.2** 是 1.x 线（源码 import `com.lowdragmc.lowdraglib`）；GTCEu **8.0.0-SNAPSHOT** 已转 `brachy.modularui`。→ **pin GTCEu 7.0.2，禁用 8.0**。

3. **不要碰 LDLib 2.x**
   2.2.49 是重写：根包 `lowdraglib2`、`gui.ui.ModularUI`、`gui.holder.IModularUIHolder`、`HeldItemUIMenuType`，且额外引入 Kotlin stdlib 2.1.20 + taffy/yoga（UI 布局引擎）。收益（新布局系统）远小于 Astra 9 个界面的重写成本。

4. **ModularUI 缺口要向第 3 组（space mods）交叉确认**
   - 事实：ModularUI 无 1.21 公开发布；GCYR 1.20.1 硬依赖它。
   - 若 GCYR 1.21.1（0.2.4）已改用 LDLib/`brachy.modularui`，本项自动消解；
   - 若没有，则 1.21.1 上 GCYR 不可用，必须降级 GCYR 相关功能或在本地自行构建 `brachy.modularui`（源码 `brachy84/ModularUI-Modern` 存在，但发布坐标**未找到证据**）。

### P1（换版本号即可）

5. **Configuration → `3.1.1`（1.21.1，NeoForge 变体）**，包名零改动；同时确认外部 `configuration` ≥ GTCEu 内嵌版本，避免双副本。
6. **Registrate**：优先用保留 `com.tterrag.registrate` 包名的 fork（Registrate Me 1.0.1 / NeoForge 1.21.1），Astra 两处 `ItemEntry` 零改动。若最终改用原生注册，只动 `HeavyElevatorModules.java:30` 与 `StationModuleRecipes.java:18`（2 处、换成 `DeferredItem`）。
7. **MixinExtras**：NeoForge 21.1.195+ 自带 ≥0.5.0，**删除 Astra/依赖链里自带的 `mixinextras-forge`**（只保留一套），避免 0.3.5/0.5.3/0.5.5 三版本仲裁问题。
8. **KotlinForForge → `5.13.0`**（KFF 5.x 覆盖 1.20.6–1.21.8）；若 GTNN 被移出 bundle，则整项删除。
9. **mezz_config**：不动，随 JEI 19.x 走。
10. **lwjgl-assimp `3.3.1` → `3.3.3`**，并同步替换 assimploader 自带的 4 组平台 natives（`windows/x64`、`windows/arm64`、`linux/x64`、`linux/arm64`、`macos/*`）。验收：进入带 assimp 碰撞的载具场景无 `UnsatisfiedLinkError`。
11. **jbullet / vecmath / stack-alloc**：保持原版本，不动。

### P2（不要升级）

12. **Orekit 锁 `12.2.1` + Hipparchus `3.1`**
    - 与 MC 版本无关，Java 21 直接可跑；
    - 升级到 13.x 需同时换 Hipparchus 4.0.1，并面对 `{Field}Orbit` rates、`SpacecraftState` 链式 getter、`NumericalPropagator` 默认 `PositionAngleType` 等破坏性变更——会直接影响 `CelestialEngine.java:216` 的轨道构造与现有 `verifyCelestial` / `verifyHvFlights` 断言；
    - 若未来确需 13/14，单独开一条升级任务，先跑通 `verifyCelestial` 再谈。
13. **EvalEx**：不直接升。它只被 ModularUI 使用，Astra 源码无引用（0 命中）。

### 本轮未取到 / 需后续补证

| 项 | 状态 |
|---|---|
| GTCEu 1.21.1 `7.0.2` 的 `META-INF/mods.toml` 内 `ldlib` / `configuration` 精确 versionRange | **未取到**（`cdn.modrinth.com` 16.5 MB jar 三次下载超时）。已用「源码 import 包名」间接证明其为 LDLib 1.x + Registrate + Configuration |
| GTCEu 7.0.2 从哪个仓库取 1.21.1 版 Registrate | **未找到证据** |
| `brachy.modularui` 的 Maven 坐标与版本线 | **未找到证据** |
| KFF 5.13.0 内置 Kotlin 精确版本 | **未找到证据**（官方 DEPENDENCY CHART 未取到，7 MB jar 下载超时） |
| LDLib 2.x 是否提供 1.x 兼容桥接包 | **未找到证据**（2.2.49 jar 内实测无 `com.lowdragmc.lowdraglib` 任何类） |
| Forge 1.21.1 上 `mixinextras-forge` 的最新版本 | 未逐一核对（已知 `0.5.5` 存在，字节码 Java 17） |

---

### 附：本轮新增的本地证据文件（均在 `.local-cache/1.21-audit/` 下，可复核）

| 文件 | 用途 |
|---|---|
| `dl/ldlib-neoforge-1.21.1-1.0.41.jar` | LDLib 1.x 在 1.21.1 的类清单 + javap 差分基准 |
| `dl/ldlib2-neoforge-1.21.1-2.2.49-all.jar` | LDLib 2.x 重写证据（`com/lowdragmc/lowdraglib2`） |
| `dl/configuration-forge-1.21.1-3.1.1.jar` | Configuration 1.21.1 包名不变证据 |
| `dl/gtceu-1.21.1-sources.jar` | GTCEu 7.0.2(1.21.1) 源码，证明仍在用 `lowdraglib` / `tterrag.registrate` / `toma.configuration` |
| `dl/gtceu-1.21.1-8.0.0-snap-sources.jar` | GTCEu 8.0 改用 `brachy.modularui` 证据 |
| `_tmp-g2/{ldlib,gtv,conf,kff,vm,v1211,v1201}.json` | Modrinth / Mojang 原始响应，供复核版本与 LWJGL/Java 基线 |
