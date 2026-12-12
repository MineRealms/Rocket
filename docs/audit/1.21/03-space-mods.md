# 1.21 依赖审计 · 第 3 组：航天/行星核心 mod 与 Astra 深度集成

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计对象：ROCKET / immersiveastra（Forge 1.20.1-47.4.29），可选后端 GCYR、Ad Astra
- 审计日期：2026-12-12
- 范围：GCYR（含 1.21 分支与发布）、Ad Astra、AssimpLoader、GCYR 类级 API/Mixin 命中、改用 Ad Astra 后的内容缺失
- 网络：GitHub API / raw.githubusercontent 可用；未使用 WebFetch 抓取 MC 百科之外的第三方站点（部分站点仅经 WebSearch 摘要）

---

## ① 结论速览

| 项目 | 1.20.1 现状（本项目） | 1.21/1.21.1 是否有同等实现 | 结论 |
| --- | --- | --- | --- |
| GCYR | 0.2.9-SNAPSHOT+2c5f875（分支 `1.20.1`，2026-09-08 构建；依赖 gtceu `[7.5,8)`、modularui `[3,)`、Forge `[47.4,)`） | **有分支但已停更**：`1.21.1` 分支 HEAD = `94de697`（2025-09-04，“Remove kjs, fix gcyr”），`mod_version=0.2.4`；最后发布 `1.21.1-0.2.4`（2024-09-29）；该分支 **GitHub Actions 运行数 = 0**（从未有 CI 构建） | **1.21 路线实质死亡**。不是“归档”，是“有分支、无发布、无 CI、落后 1.20.1 五个版本” |
| GCYR 类 API（Astra 直接引用） | 6 个类 + 5 个 Mixin 硬目标 | 6 个类 **同名仍在**，但 3 处签名/字段改名、1 个类被删 | 可迁移，但**不是零改动**，见 ③ |
| Ad Astra | 1.20.1 Forge 最新 1.15.21（2026-09-07）；GTNN 可选依赖 `[1.15.18,)` | **1.21.1 有官方维护**：1.16.19→1.16.26（2026-08-29→2026-09-13），**仅 Fabric + NeoForge，无 Forge** | 1.21 唯一可用航天后端；`Planet` record 字段与 1.20.1 **完全一致**，provider 迁移成本低 |
| AssimpLoader | 1.0.0-forge（`cn.minerealms.assimploader`，内嵌 lwjgl-assimp 3.3.1） | 源码 `multiversion` 分支有 `1.21.1-neoforge` 节点（JDK21、NeoForge 21.1.259、lwjgl-assimp 3.3.3），RigWorks 已按 `assimploader-1.21.1-1.0.0-neoforge.jar` 使用 | **同等实现存在**，包名 `cn.minerealms.assimploader.*` 不变；迁移主体按 2026-11-20 计划文档“已完成”，但 CI/专服/阴影仍“待验” |
| Cosmic Horizons | 无 | **无 1.21 构建**（仅 Forge 1.20.1，Very Alpha，创造模式限定，且不兼容 Embeddium/Oculus/Distant Horizons） | 不能作为 1.21 替代；无 GT 兼容 |
| 内容缺失 | — | 改用 Ad Astra 后：比邻星 b、黑洞轨道、卫星系统、火箭扫描仪装配、GCYR 行星 codec/数据包键、GCYR 天空 hook、id_chip 行星选择全部缺失 | 见 ⑤ |

**总判定（置信度）**
- GCYR 1.21 不可依赖：**高置信**（分支日期、发布列表、Actions 计数均为一手 API 数据）
- Ad Astra 1.21.1 可用但强制 NeoForge：**高置信**
- AssimpLoader 1.21.1 可用：**中高置信**（源码节点 + 下游 RigWorks 产物命名；未见公开 Modrinth/CurseForge 1.21 条目）
- GTCEu 1.21.1 落后（7.0.2 vs 1.20.1 的 7.5.3）导致 GCYR 1.21 必须重编：**中置信**（由发布列表推断，未见官方声明）

---

## ② 逐项证据

### 2.1 GCYR 仓库与分支

| 证据 | 值 | 来源 |
| --- | --- | --- |
| 仓库状态 | `archived=false`，`default_branch=1.20.1`，`pushed_at=2026-09-08T18:33:57Z`，`open_issues=12`，stars 40 | https://api.github.com/repos/Argent-Matter/gcyr |
| 分支 `1.20.1` HEAD | `2c5f87502ba4357ed3ea9f341535a6ad31d3d4c6`（= 本项目固定的 commit） | https://api.github.com/repos/Argent-Matter/gcyr/branches |
| 分支 `1.21.1` HEAD | `94de6972cd36d41011c54d8c70a6c3b5c9dd1f60`，提交时间 **2025-09-04**，message `Remove kjs, fix gcyr` | https://api.github.com/repos/Argent-Matter/gcyr/commits/94de6972cd36d41011c54d8c70a6c3b5c9dd1f60 |
| `1.21.1` 分支 gradle.properties | `mod_version=0.2.4`、`loader_version_range=[4,)`（NeoForge/FML4）、`parchment 1.21/2024.07.28` | https://raw.githubusercontent.com/Argent-Matter/gcyr/1.21.1/gradle.properties |
| `1.21.1` 分支 CI | `actions/runs?branch=1.21.1` → `total_count: 0` | https://api.github.com/repos/Argent-Matter/gcyr/actions/runs?branch=1.21.1 |
| 最近 CI（全仓库） | 5 条全部在 `1.20.1` 分支，最新 2026-09-08，`Latest Build` / `Java Formatting check` 均 success（对应 PR #123 Rocket Flight Mechanics Rework） | https://api.github.com/repos/Argent-Matter/gcyr/actions/runs?per_page=5 |
| 1.21.1 发布史 | `1.21.1-0.2.2`（2024-09-14，GT 1.4.1）→ `0.2.3`（09-26）→ `0.2.4`（09-29，GT 1.4.4）；此后 **无 1.21.1 发布** | https://modrinth.com/mod/gcyr/changelog |
| 1.20.1 发布史（对照） | 0.2.5（2024-11-14）→ 0.2.6（2024-12-23）→ 0.2.7（2025-09-16）→ 0.2.8（2026-02-10）→ **0.2.9（2026-07-01）** | 同上 |
| 本项目固定 jar 元数据 | `version="0.2.9-SNAPSHOT+2c5f875"`、`loaderVersion="47"`、`gtceu [7.5,8)`、`modularui [3,)`、`kubejs [2001.6,)`(optional) | `forge-1.20.1-47.4.29-mdk/libs/gcyr-...-2c5f875.jar!/META-INF/mods.toml` |

> 判断：`1.21.1` 分支自 2025-09-04 起无提交、无 CI、无发布；与 1.20.1 的 0.2.9 相比落后约 5 个内容版本（0.2.5–0.2.9 的热防护织物、矿石生成调整、regolith 下落、磁箔配方等全部只在 1.20.1）。

### 2.2 1.21 生态的“精神续作”覆盖度

| 候选 | 1.21 状态 | 行星 | 火箭 | 卫星 | 空间站 | 氧气/温度 | 天空渲染 | GT 兼容 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| GCYR 1.21.1（0.2.4） | 2024-09 停更 | 有（codec 化，键名已改） | 有（自研 RocketEntity） | 有 | 有（Packager + SavedData） | 有 | 有（ClientModSkies） | 需 GT 1.4.x 时代 API，与 7.0.2 不兼容 |
| Ad Astra 1.21.1 | **活跃**（1.16.26，2026-09-13） | 6 行星 + 6 轨道（moon/mars/venus/mercury/glacio + earth） | 有（Launch Pad + Rocket） | **无** | 有（轨道站，机制不同） | 有（GCYR 的 EntityOxygenSystem 反抄自 Ad Astra） | 有（自有 PlanetRenderer） | 无原生 GT 集成 |
| Cosmic Horizons | **无 1.21**（官方 FAQ：“目前只支持 Forge 1.20.1，之后才会支持 NeoForge 1.21.1”） | 3D 星系、球体渲染，创造模式 only | 规划中（自研飞船） | 无 | 无 | 有重力/环境差异 | 强（Soul Shade 依赖） | 无 |

结论：1.21 上 **不存在** 能对等替换 GCYR 的 GregTech 航天 mod；Ad Astra 是唯一“内容可用 + 有人维护”的选择，但把 GT 工业闭环外包给本项目自己。

### 2.3 Ad Astra

| 证据 | 值 | 来源 |
| --- | --- | --- |
| 1.20.1 最新 | `1.15.21`，2026-09-07，Forge（另有 Fabric/Common 构建） | https://modrinth.com/mod/ad-astra/versions |
| 1.21.1 版本序列 | `1.16.19`…`1.16.26`，2026-08-29 → 2026-09-13，**仅 Fabric / NeoForge**（`adastra-1.21.1-1.16.26-neoforge.jar`） | https://www.curseforge.com/minecraft/mc-mods/ad-astra/files |
| 分支 | `1.21.1` HEAD `45abf0ec`，仓库已有 `1.20.1`、`1.20.4`、`1.21.1`、`new-rework` 等分支 | https://api.github.com/repos/terrarium-earth/Ad-Astra/branches |
| 1.21.1 `Planet` API | `record Planet(ResourceKey<Level> dimension, boolean oxygen, short temperature, float gravity, int solarPower, ResourceLocation solarSystem, Optional<ResourceKey<Level>> orbit, int tier, List<ResourceKey<Level>> additionalLaunchDimensions)` + `CODEC` + `BYTE_CODEC` | https://raw.githubusercontent.com/terrarium-earth/Ad-Astra/1.21.1/src/main/java/earth/terrarium/adastra/api/planets/Planet.java |
| 1.20.1 `Planet`（本项目已核对） | 字段完全相同（见 docs/22 `4.1 第 93 行） | https://github.com/terrarium-earth/Ad-Astra/blob/5a986665…/common/src/main/java/earth/terrarium/adastra/api/planets/Planet.java |
| 依赖 | 1.21.1 需 Botarium / Resourceful Lib / Resourceful Config / Common Storage Lib；1.20.1 需 Botarium 等 | 版本页 |

**关键**：Ad Astra 的 `Planet` 记录在 1.20.1 与 1.21.1 之间 **字段零变化**，只把 `Codec` 旁边加了 `ByteCodec`（1.21 网络序列化换代）。这与 GCYR 的 `Planet` 正好相反（见 ③）。因此 **把 Ad Astra 作为 1.21 主后端，比强行复活 GCYR 1.21 便宜得多**。

### 2.4 AssimpLoader

| 证据 | 值 | 来源 |
| --- | --- | --- |
| 1.21.1 节点存在 | `multiversion` 分支、Stonecutter 双节点：`1.20.1-forge`(Java17/Forge 47.1.3) 与 `1.21.1-neoforge`(Java21/NeoForge 21.1.259)，lwjgl-assimp 3.3.1 → 3.3.3，pack_format 15 → 34 | https://raw.githubusercontent.com/MineRealms/AssimpLoader/multiversion/docs/roadmap/1.21.1_MIGRATION_PLAN.md（2026-11-20） |
| 迁移状态 | “迁移主体已完成”，两节点各 482 单测 0 失败；待验：无光影对比、模型/阴影回归、Photon/LDLib2 实操、专用服务器、GitHub Actions 实跑 | 同上 |
| 快速开始仍写“1.21.1 NeoForge 移植在 multiversion 分支进行中” | 与上面计划文档措辞不一致（文档滞后） | https://github.com/MineRealms/AssimpLoader/blob/multiversion/docs/guides/QUICK_START.md |
| 下游已实际使用 1.21.1 产物 | RigWorks 安装说明要求 `assimploader-1.21.1-1.0.0-neoforge.jar` + `rigworks-1.21.1-1.0.0-neoforge.jar` | https://github.com/MineRealms/RigWorks/blob/main/docs/guides/QUICK_START.md |
| 同名干扰项 | MCBBS/MC百科另有 `Lwjgl Assimp Model`（modid `assimp`，Fabric/NeoForge 1.21.1，作者 cn-chen-git），**是另一个项目**，不是 `cn.minerealms.assimploader` | https://www.mcmod.cn/class/26846.html |

**结论**：Astra 用的 `cn.minerealms.assimploader.core.AssimpModelLoader / ModelImportMode / model.AssimpScene / render.base.BaseAssimpRenderer` 在 1.21.1 节点仍属同一包根（RigWorks 继承 `BaseAssimpRenderer` 的写法未变）。迁移风险主要是 **Iris/Sodium 取代 Oculus/Embeddium** 与 **1.21 渲染管线（BufferBuilder/MeshData、DeltaTracker）**，不是 API 缺失。若不想依赖该 mod，替代方案是自研 GLTF/GLB 加载（不推荐：模型量、动画、PBR、碰撞代理都要重做）。

### 2.5 本项目侧引用位置（用于改动估算）

| 用途 | 文件 |
| --- | --- |
| 行星 provider（`Planet`、`PlanetData`） | `forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/compat/gcyr/GcyrPlanetProvider.java:3-4`，`discover()` 在 `:24-40`，`destination()` 在 `:52` |
| 天空表接管 | `.../compat/gcyr/client/GcyrClientSky.java:16`（`ClientModSkies.DIMENSION_SPECIAL_EFFECTS`，用点在 `:29`、`:34`） |
| 卫星遥测 | `.../telemetry/TelemetrySatellites.java:3`、`:17-22` |
| 反射式预检 | `.../compat/GcyrCompatibility.java:51-107`（按类名+方法描述符探测，1.21 分支可继续用来自证“不可用”） |
| Mixin manifest | `forge-1.20.1-47.4.29-mdk/src/main/resources/immersiveastra.gcyr.mixins.json:7-8` |

---

## ③ GCYR 类级差异 / 失效清单（1.20.1 → 1.21.1 分支）

### 3.1 Astra 直接 import 的类

| Astra 使用 | 1.21.1 分支现状 | 差异 | 处置 |
| --- | --- | --- | --- |
| `argent_matter.gcyr.api.space.planet.Planet` | **存在** `api/space/planet/Planet.java` | ⚠ **accessor 全改名**：`dimension()`→`level()`、`orbitDimension()`→`orbitWorld()`、`parentDimension`→`parentWorld`；**删除 `distanceFromParent`**；数据包 JSON 键 `"dimension"/"orbit_dimension"`→`"world"/"orbit_world"`；新增 `STREAM_CODEC`（1.21 `StreamCodec`） | `GcyrPlanetProvider.java:30-36` 需逐字段改写；**旧 GCYR 行星数据包不兼容** |
| `argent_matter.gcyr.data.loader.PlanetData` | **存在**，`planets()` 仍返回 `Map<ResourceLocation, Planet>`，`getPlanet/getPlanetId/isOrbitLevel/isSpaceLevel/getWorldTemperature` 均在 | 内部改用 NeoForge `PacketDistributor`；加载路径仍 `SimpleJsonResourceReloadListener("gcyr/planets")` | provider 的 `PlanetData.planets().values()` 可原样保留 ✅ |
| `argent_matter.gcyr.client.dimension.ClientModSkies` | **存在**，`public static void register()` + `DIMENSION_SPECIAL_EFFECTS`（Map）+ `registerDimensionEffects` | 仅泛型擦除；`DimensionEffects` 构造签名可能变 | `EarthOrbitSkyMixin`（`@At TAIL` on `register`）**可继续命中** ✅；`GcyrClientSky` 的 Map 操作可保留 |
| `argent_matter.gcyr.common.entity.RocketEntity` | **存在**；`public void startRocket()`、`private void goToDestination()` | `goToDestination` 仍无参；方法名未变 | `RocketEntityLaunchMixin` **可命中** ⚠ 私有方法在 1.21 仍可 Mixin，但需重建 refmap |
| `argent_matter.gcyr.common.entity.RocketGravity` | ❌ **类已删除**（`common/entity` 只剩 `RocketEntity.java` + `data/`；`RocketEntity` 内也无该引用） | 1.20.1 有 `RocketGravity.java`（1546 B）；1.21.1 无对应 | `RocketGravityMixin`（`RocketGravityMixin.java:10`，`@Inject get(Level)`）**整条失效**，需换 hook（重力现由 `Planet.gravity()` 驱动）；`GcyrCompatibility.java:107` 的探测会返回 false → 自动降级但轨道失重逻辑丢失 |
| `argent_matter.gcyr.common.machine.multiblock.RocketScannerMachine` | **存在**；`public void setRocketBuilt(boolean)` **签名不变** | 内部改用 `IMachineBlockEntity` + LDLib GUI（GT 7.0 风格） | `RocketScannerMachineMixin` **可命中** ✅ |
| `argent_matter.gcyr.api.space.satellite.capability.SatelliteWorldSavedData` | **存在**；`@Nullable static SatelliteWorldSavedData getOrCreate(ServerLevel)`、`@Getter getSatellites()` | `SavedData.Factory<>` + `getDataStorage().computeIfAbsent(...)`（1.21 API）——**类内已适配**，Astra 调用面不变 | `TelemetrySatellites` **可直接编译** ✅ |

### 3.2 Mixin manifest 全量目标（`immersiveastra.gcyr.mixins.json`）

| Mixin | 目标 | 1.21.1 命中 | 说明 |
| --- | --- | --- | --- |
| `RocketScannerMachineMixin` | `common.machine.multiblock.RocketScannerMachine#setRocketBuilt(Z)` | ✅ | 同名同描述符 |
| `RocketEntityLaunchMixin` | `common.entity.RocketEntity#startRocket()V` / `#goToDestination()V` | ✅ | `goToDestination` 为 private，仍可注入 |
| `RocketGravityMixin` | `common.entity.RocketGravity#get(Level)D` | ❌ | 类被删 |
| `CabinOxygenMixin` | `common.entity.data.EntityOxygenSystem#oxygenTick(LivingEntity;ServerLevel;)V` | ✅ | 1.21.1 签名 `public static void oxygenTick(LivingEntity, ServerLevel)` 一致 |
| `CabinTemperatureMixin` | `common.entity.data.EntityTemperatureSystem#temperatureTick(...)` | ✅（需 1.21 内核对 `ServerLevel` 参数） | 类仍在 `common/entity/data` |
| `EarthOrbitSkyMixin` | `client.dimension.ClientModSkies#register()V` | ✅ | 仍存在 |
| `EarthOrbitEffectsMixin` | `net.minecraft.client.multiplayer.ClientLevel#effects()`（`m_104583_`） | ⚠ | 目标是原版类；1.21 映射名/reobf 变化，需重跑 refmap（属平台迁移范畴） |
| `PollutionLegacyGcyrFuelMixin` | `meowmel.pollution.loaders.recipes.GCYRRocketFuels#init(Consumer)V` | ⚠ | 依赖 Pollution 1.21 是否移植；GCYR 1.21.1 分支仍有 `GCYRRecipeTypes`，故 `GcyrCompatibility` 的“旧类存在→禁用”判定仍有效 |
| `GcyrOrePropertyMixin` | `common.data.material.GCYRMaterials#modifyMaterials()V` | ❌ 路径变更 | 1.21.1 分支把 `GCYRMaterials` 从 `common/data/material/` **上提到 `common/data/`**（同时 `GCYRBlocks/Items/Machines/...` 全部扁平化），`targets=` 字符串必须改包 |
| `GtcaFoundationRecipeMixin` | `net.mordgren.gtca...SpaceInfrastructureRecipes#casings` | ⚠ | 取决于 GTCA 是否出 1.21 |
| `GtcaPropyneRecipeMixin` | `...ChemicalRecipes#mappline` | ⚠ | 同上 |
| `GtnnNaquadahReactorRecipeMixin` | `dev.arbor.gtnn...NaquadahReactor#machine` | ⚠ | 取决于 GTNN 1.21 |

> 汇总：**9 条硬目标里 7 条仍是同名类**，2 条（`RocketGravity`、`GCYRMaterials` 包路径）在 1.21.1 分支上不成立。Mixin 面不是主要障碍，**主要障碍是 GT/加载器版本**。

### 3.3 结构与生态级差异（比类名更致命）

1. **GT API 代差**：本项目固定的 GCYR 依赖 `gtceu [7.5,8)`；GCYR `1.21.1-0.2.4` 时代是 GT 1.4.4。GTCEu 在 1.21.1 的公开文件止于 **`1.21.1-7.0.2`（2025-07）**，而 1.20.1 已到 `7.5.3`（2026-04）。GT 7.0 对附加组件是破坏性重构（注册方式、配方修改器、KJS 机器注册、块/物品渲染）。→ GCYR 1.21 若要支持 7.0.2，必须整体重编；分支最后提交（2025-09-04）虽晚于 GT 7.0.0（2025-07），但**无 CI、无发布**，不能视为已验证。
2. **GUI 栈**：1.21.1 分支的 `RocketScannerMachine` import `com.lowdragmc.lowdraglib.gui.*` + `IMachineBlockEntity`；本项目 1.20.1 的 GCYR 强制 `modularui [3,)`。两条 GUI 依赖线不同，跨版本混用会直接 `NoClassDefFoundError`。
3. **维度注册**：1.20.1 jar 有 `common/data/dimension/GCYRDimensions`；1.21.1 分支只有 `GCYRDimensionTypes` + `GCYRDimensionMarkers`（1.21 用 level stem/维度类型注册）。行星维度 JSON 结构随之改变。
4. **配方**：`rocket_fuel` codec 化在 1.21.1 保留（`GCYRRecipeTypes.java` 仍在），但 `GCYRRecipeTypes` 从 `common.data` 迁到同级（1.20.1 亦为同级）；`GcyrCompatibility.java:98` 的“旧类存在→禁用 Pollution legacy 配方”检查逻辑需复核类路径。
5. **Oxygen/Temperature 语义**：1.21 分支的 `EntityOxygenSystem` 引用 `GCYRTags`（`data.recipe` 包，1.20.1 亦为 `data/recipe`）、`SpaceSuitArmorItem`、`GCYRConfig.INSTANCE.server.enableOxygen`（configuration 库）。Astra 的“舱内豁免”注入仍有效，但**宇航服/热防护内容只在 1.20.1 的 0.2.9**（0.2.9 新增thermal insulation & heat shielding fabrics），1.21 没有 → 金星/水星/轨道站的热/冷伤害规避在 1.21 无对应物品。

---

## ④ Astra provider 解耦能否在 1.21 复用？迁移代价分级

### 4.1 架构现状（本项目）

- `PlanetProvider` 接口 + `GcyrPlanetProvider` 实现（`compat/gcyr/GcyrPlanetProvider.java`），注册/选择逻辑见 `platform/forge/IntegrationService`，配置项 `sharedPlanetProvider`（`docs/22-provider-decoupling.md:120-132`）。
- GCYR 的接管全部集中在 `compat/gcyr/**` + `gcyr/mixin/**` + `resources/immersiveastra.gcyr.mixins.json`，并有 `GcyrCompatibility` 反射预检（`:51-107`）与 `GcyrMixinPlugin` 门控 → **“装了但版本不对”会静默降级而不是崩溃**，这是 1.21 迁移最值钱的资产。
- 结论：**provider 解耦本身 100% 可复用到 1.21**（接口只依赖 `ResourceKey<Level>`、`BodyDefinition`、`ItemStack`，不依赖 GCYR 类型）。问题在于**后端实现**。

### 4.2 迁移代价分级

| 级别 | 内容 | 预计工作量 | 备注 |
| --- | --- | --- | --- |
| **A（低，纯符号）** | `GcyrPlanetProvider` 改 `Planet` accessor（`level()/orbitWorld()`）、`GcyrClientSky`、`TelemetrySatellites`、`ClientModSkies` Mixin、`RocketEntity`/`RocketScannerMachine`/`EntityOxygenSystem`/`EntityTemperatureSystem` 四条 Mixin | 1–2 人日（改完还要等 GCYR 有可用 1.21 构建） | 类都在，只换字段名/包名 |
| **B（中，逻辑重写）** | `RocketGravity` 消失 → 轨道失重改由 `Planet.gravity()` 或自研属性挂钩；`GCYRMaterials` 包路径；行星数据包 `world/orbit_world` 键迁移；`EarthOrbitEffectsMixin` 的 1.21 映射与 `DimensionSpecialEffects` API | 3–5 人日 | 会牵动 `dimension/PlanetRegistry`、`FlightEnvironment` |
| **C（高，维护分叉）** | 自行把 GCYR 1.21.1 分支打到 GT 7.0.2 / NeoForge 21.1.x 并出构建；或自己维护 `1.21.1` 分支的内容回填（0.2.5–0.2.9 全部内容） | 数周～数月，且需跟随 GT 7.x 破坏性变更 | **不建议**：等于接盘一个上游已停更的 GT 附加组件 |
| **D（高，但方向正确）** | 改用 Ad Astra 1.21.1 作唯一后端：新增 `AdAstraPlanetProvider`（`Planet` 字段与 1.20.1 一致，`docs/22:93` 已核对；1.21.1 仅加 `ByteCodec`）；需要新的火箭/环境/天空接管 Mixin（Ad Astra 的 launch、oxygen、gravity、sky 全是自有类） | 2–3 周（= docs/22 `6.1 D8 “Ad Astra 单后端” + `185-205 航行架构） | 只能跑 NeoForge；Forge 1.21.1 无 Ad Astra |
| **E（极高/否决）** | Cosmic Horizons 作 1.21 后端 | 不可行 | 无 1.21 构建、无 GT、创造模式限定、与 Embeddium/Oculus/DH 冲突 |

### 4.3 建议路线（供主代理决策）

1. **Forge 1.20.1 线**：维持现状（GCYR 0.2.9-SNAPSHOT 固定 commit），不追 GCYR 1.21。
2. **1.21 线**：目标平台只能是 **NeoForge 1.21.1**（GCYR/Ad Astra/AssimpLoader/RigWorks 在 1.21 全部只有 NeoForge 或 NeoForge+Fabric）。后端选 **Ad Astra 1.16.26**，GCYR 适配器整组 `required:false` + 预检直接判负（保持“装了也不启用”而不是崩）。
3. 迁移顺序：先 `AdAstraPlanetProvider` + 环境/重力读取（复用 `PlanetRegistry`/`FlightEnvironment` 抽象），再补火箭/天空接管；GCYR mixin 组作为**死代码保留**，等上游复活再议。

---

## ⑤ 内容缺失：改用 Ad Astra / 无 GCYR 的 1.21 方案会丢什么

| GCYR 内容 | Ad Astra 1.21.1 对应 | 对文档的影响 |
| --- | --- | --- |
| 行星 codec（`gcyr/planets/*.json`，含 `translation/galaxy/solar_system/world/orbit_world/rocket_tier/gravity/has_atmosphere/days_in_year/temperature/solar_power/has_oxygen/button_color`） | `ad_astra` 行星数据（`Planet` 记录字段更少：无 `hasAtmosphere`、无 `daysInYear`、无 `galaxy`、无 `translation`） | **docs/25 `5** 六组轨道（overworld/luna/mars/venus/mercury/proxima_centauri_b/black_hole）→ Ad Astra 只有 earth/moon/mars/venus/mercury/**glacio**；**比邻星 b、黑洞轨道无对应**；`hasAtmosphere` 缺失需自建 profile（25 `5 表格的“薄大气/无大气”列要改写） |
| 卫星系统（`SatelliteWorldSavedData`、轨道激光/采矿激光） | **无** | docs/21 卫星产业链、`TelemetrySatellites` 的卫星遥测行全部失效；1.21 只剩自研站点资产 |
| 火箭扫描仪装配（`RocketScannerMachine.setRocketBuilt` 扫方块→实体、拆解回方块） | Ad Astra 用 Launch Pad + 预制 Rocket（无“扫描建筑变载具”） | docs/24 `3 六个运输家族里的“GCYR 火箭”路线、docs/18 的装配实测记录在 1.21 无对应；本项目 `replacesRockets()` 抑制逻辑失去对象 |
| 空间站配方逻辑（`SpaceStationPackagerMachine` + `SpaceStationWorldBorderHelper` + `StationWorldSavedData`） | Ad Astra 有“轨道站”但走自己的配方/维度机制 | docs/29（玩家空间站、隔离区域）、docs/40（S-0 模块化轨道站）里“沿用 GCYR 站体/打包机”的部分要换；**我方 `StationService`/`StationModules` 本身不依赖 GCYR，可保留** |
| 天空 hook（`ClientModSkies.DIMENSION_SPECIAL_EFFECTS` + `PlanetSkyRenderer`） | Ad Astra 自有 `PlanetRenderer`/行星天空，无同名可写表 | docs/25 `7（原版/Oculus 两路径）、`ShaderpackBridge`、`EarthOrbitVisuals` 需重写接管点；1.21 还要面对 Iris 而非 Oculus |
| 行星选择 GUI（`gcyr:id_chip` + `PlanetIdChipBehaviour` 存维度坐标） | Ad Astra 用“planet selector”界面 + 火箭目的地字段，无 id_chip | `GcyrPlanetProvider.destination(ItemStack)`（`:52-60`）整段失效；`DestinationResolver.fromItem` 需新物品映射，docs/22 `7 “Ad Astra 航行”已列为 D8 TODO |
| 氧气/温度（`EntityOxygenSystem`/`EntityTemperatureSystem` + 0.2.9 热防护织物、宇航服热升级） | Ad Astra 有氧气系统（GCYR 反抄自它）与温度，但**无 0.2.9 的热/冷防护织物与 smithing 升级** | docs/24 `2 电压进度里的宇航服门槛、docs/36 EVA 供电、金星/水星/轨道站生存条件在 1.21 需重做装备线 |
| GCYR 独有矿物/行星岩（`GCYROres`、regolith 变体、`PlanetResources`） | Ad Astra 自有 ores（Desh/Ostrum/Calorite 等） | **docs/41** 星球资源表（月球钛铁矿…比邻星 b 硅岩/沥青铀矿，ZPM 档）**整表需重挂**：Ad Astra 无比邻星 b、无水星？有 mercury 但矿脉种类不同；虚拟矿脉（GT bedrock vein）可按维度重定义，实体矿需重做 worldgen；docs/24 `220 的 Desh/Ostrum/Calorite 条件配方反而更顺 |
| Dyson Sphere / 系外行星 / 黑洞（`api/space/dyson`、`new-dyson` 分支） | 无 | 远期内容，docs/21 已列远期，不影响近期 |

**净结论**：1.21 若换 Ad Astra，**保留**：我方任务/物理/站点/发射场/工业（docs/24、29、40、41 的“我方新增”部分）；**丢失**：比邻星 b 与黑洞轨道、卫星、GCYR 装配式火箭、id_chip 选星、GCYR 热防护装备、GCYR 独有矿脉与行星岩；**需重写**：docs/25 全表、docs/41 资源表、docs/40 的 GCYR 站体沿用段。

---

## ⑥ 证据受限 / 未验证（必须标注）

1. **GCYR 1.21.1 分支是否真的能对 GT 7.0.2 编译**：无 CI 记录（`total_count: 0`），未本地构建；`dependencies.gradle` 在 `1.21.1` 分支返回 404（依赖可能写在 `build.gradle`/版本目录），未取得确切 GT/KJS 版本。→ 结论按“未验证/倾向不可用”处理。
2. **AssimpLoader 1.21.1 是否已在 Modrinth/CurseForge 公开发布**：仅见源码节点与 RigWorks 安装说明；未检索到公开 1.21 版本条目，可能为“随 RigWorks 分发”。若需正式发布，需补检索或询问作者。
3. **Ad Astra 1.21.1 是否有 Forge 构建**：mcreference 声称 1.21.1 支持 Forge，但 Modrinth/CurseForge 文件列表只有 `-fabric` 与 `-neoforge`。按 **仅 Fabric/NeoForge** 判定（中高置信）。
4. **Cosmic Horizons 1.21 时间表**：仅有 CurseForge 描述中的“soon supporting NeoForge 1.21.1”，无发布日期；不作为可用项。
5. **Pollution / GTCA / GTNN 的 1.21 状态**：不在本组范围（由其它组负责），但 `PollutionLegacyGcyrFuelMixin`、`Gtca*Mixin`、`Gtnn*Mixin` 能否存续完全取决于它们。
6. 未核对 1.21.1 分支的 `META-INF/neoforge.mods.toml`（路径 404），故 GCYR 1.21.1 的 GT/NeoForge 版本约束区间未取得。

---

## 参考链接汇总

- GCYR 仓库 / 分支 / CI：https://github.com/Argent-Matter/gcyr · https://api.github.com/repos/Argent-Matter/gcyr/branches · https://api.github.com/repos/Argent-Matter/gcyr/actions/runs?branch=1.21.1
- GCYR 1.21.1 关键源码：`api/space/planet/Planet.java`、`data/loader/PlanetData.java`、`client/dimension/ClientModSkies.java`、`common/entity/RocketEntity.java`、`common/machine/multiblock/RocketScannerMachine.java`、`api/space/satellite/capability/SatelliteWorldSavedData.java`（raw.githubusercontent.com/Argent-Matter/gcyr/1.21.1/...）
- GCYR 发布历史：https://modrinth.com/mod/gcyr/changelog · https://modrinth.com/mod/gcyr/version/2xXrBDrs
- Ad Astra：https://modrinth.com/mod/ad-astra/versions · https://www.curseforge.com/minecraft/mc-mods/ad-astra/files · https://raw.githubusercontent.com/terrarium-earth/Ad-Astra/1.21.1/src/main/java/earth/terrarium/adastra/api/planets/Planet.java
- AssimpLoader：https://raw.githubusercontent.com/MineRealms/AssimpLoader/multiversion/docs/roadmap/1.21.1_MIGRATION_PLAN.md · https://github.com/MineRealms/AssimpLoader/blob/multiversion/docs/guides/QUICK_START.md
- Cosmic Horizons：https://curseforge.com/minecraft/mc-mods/cosmic-horizons
- GTCEu 1.21.1 发布列表：https://obmodin.com/de-de/curseforge/890405/gregtechceu-modern · https://bbsmc.net/mod/gregtechceu-modern/version/mc1.21.1-7.0.0
