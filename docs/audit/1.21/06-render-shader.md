# 第 6 组审计：客户端渲染 / 光影链（1.20.1 → 1.21）

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计对象：ROCKET / immersiveastra（Forge 1.20.1-47.4.29）
- 目标版本：Minecraft 1.21 / 1.21.1（区分 Forge 51/52 与 NeoForge 21.1）
- 审计日期：2026-12-12
- 方式：本地 jar/源码静态核验（javap + jar 元数据）+ 公开元数据/源码检索。**未修改任何项目源码**。
- 上一轮中断：`.local-cache/1.21-audit/` 仅有 `07-platform-migration.md`，本文件为重新完成的第 6 组结果。

---

## ① 结论速览

| 组件 | 1.21 / 1.21.1 同等实现 | 内容缺失 | API 差异 | 置信度 |
|---|---|---|---|---|
| Oculus 1.20.1-1.8.0 | **不存在 Forge 1.21 版**。Forge 上停更于 1.20.1；1.21.1 官方路线是 **Iris 1.8.x + Sodium 0.6/0.8（NeoForge）**，另有第三方 **NeOculus / NeoPoculus（NeoForge 1.21.1，依赖 Embeddium）** | Forge 51/52 上无任何 Iris 系光影 mod → 光影链整体缺失 | `net.irisshaders.iris.*` 包名不变；`Iris` 关键方法签名在 Oculus 1.8.0 与 Iris 1.8.x 中**一致**（已逐条 javap 对比） | 高 |
| Embeddium 0.3.31（含 rubidium 0.7.1 stub + jarjar mixinextras 0.3.5） | Embeddium 阵容 **停止更新**：Forge 仅到 1.20.2，NeoForge 有 1.21–1.21.1 构建（版本号未核实，需查 Modrinth 文件列表） | Forge 1.21/1.21.1 **无 Embeddium**；`rubidium` 兼容 id 在 1.21 生态消失；`mixinextras 0.3.5` 由 NeoForge 自带 | Sodium 0.6.0 起官方支持 NeoForge（原生 FRAPI，Indium 不再需要） | 高（NeoForge 构建版本号：中） |
| RocketFlow_ROCKET.zip（shaders.properties profile/screen/sliders、composite1–7、deferred1、final、gbuffers_*、shadow、shadowcomp、dh_*） | Iris 1.8.x 仍支持 OptiFine 程序集与 `profile.*/screen=/sliders=`；1.8 新增 shadow 子程序并改动 block ID 语义 | 无程序被移除的证据；但 `block.properties`/`entity.properties` 的数值 ID 语义在 1.8 变为无符号（-1 除外） | 1.21.2+ 才有管线重构（`shaders/core/` → `shaders/`、`ShaderInstance`→`CompiledShaderProgram`）；**1.21.1 无此变化** | 中（个别 1.8 细节需实机） |
| shaderpack-extension（`lib/rocket/*.glsl` + 注入 uniform/采样器） | 依赖的 Iris 注入点（`CommonUniforms.generalCommonUniforms`、`IrisSamplers.addCompositeSamplers`、`UniformHolder`/`SamplerHolder` 反射）在 1.8.x 中签名不变 | **`OculusTerrainPatchMixin` 目标类 `iris.pipeline.SodiumTerrainPipeline` 在 1.8 已不存在**，`TransformPatcher.patchSodium` 由 9 参变 8 参 → 地形 patch 复用优化丢失 | uniform 名（`rocketAltitude` 等）与 GLSL 逻辑可沿用 | 高（类不存在）/ 中（其余注入点实机） |
| AssimpLoader（`BaseAssimpRenderer`、`AssimpRenderTypes`、`OculusShaderInjector`、`mixin/iris/ShaderProgramMixin`） | `RenderType.create` + `RenderStateShard` 在 1.21.1 仍存在；其 `OculusProgramMixinPlugin` 已经按版本门控 `oculus 1.8.0` / `iris 1.8.12`，说明源码已预留 1.21.1 Iris | 1.21.4 起物品模型改 `items/*.json`，`AssimpModelItem`/`AssimpBakedModel` 需重写（不影响 1.21.1） | 1.21.2+ 用 `RenderPipeline` 取代 `RenderStateShard/CompositeState`；1.21.5+ 用 `GpuDevice`/`RenderPass` | 高 |
| Astra 自定义 `shaders/core/*.json`（orbit_surface / rocket_plume / orbit_sky）+ `OrbitShaders`/`AtmosphereRenderer` | 1.21.1 仍是 `ShaderInstance` + `RegisterShadersEvent` 模型、`shaders/core/` 路径、JSON `blend/attributes/samplers/uniforms` 结构 | — | `RenderSystem.setShader*/setShaderTexture`、`Tesselator.getBuilder().begin()` 在 1.21.2 被移除；`DimensionSpecialEffects` 天空在 1.21.2 被 `SkyRenderer` 取代 | 中高（1.21.1 可移植）/高（1.21.2+ 必改） |
| Astra client mixins.json（`compatibilityLevel: JAVA_17`） | 需改 `JAVA_21`（类文件 65） | — | 5 个 Oculus mixin 中 1 个目标类消失；其余 MC mixin 目标（`ClientPacketListener#handleRespawn`、`PacketUtils#ensureRunningOnSameThread`、`Camera#setup`、`GameRenderer#getProjectionMatrix`、`ClientChunkCache`）在 1.21.1 大体同名，但混入签名需逐条复核 | 中 |

**一句话结论**：渲染链只有在 **NeoForge 1.21.1 + Iris 1.8.12（或 1.8.14-beta.1）+ Sodium 0.6/0.8** 上才成立；Forge 1.21.1（52.x）与 1.21.2+ 均不可作为近期目标。GLSL 层改动量小，Java 侧改动集中在 Oculus/Oculus 专属 mixin、事件包名与 Java 21。

---

## ② 逐项证据

### 2.1 本地基线（可复现）

| 事实 | 证据位置 |
|---|---|
| Oculus 1.8.0，`provides=iris`，依赖 `embeddium [0.3.1,)`（`mandatory=false`，side CLIENT），`minecraft [1.20.1]` | `forge-1.20.1-47.4.29-mdk/libs/oculus-mc1.20.1-1.8.0.jar!/META-INF/mods.toml` |
| Embeddium 0.3.31+mc1.20.1，附 `rubidium 0.7.1` 桩模块，`META-INF/jarjar/mixinextras-forge-0.3.5.jar` | `libs/embeddium-0.3.31+mc1.20.1.jar`（mods.toml、jarjar 列表） |
| Oculus 内部签名：`Iris.getCurrentDimension()` → `shaderpack.materialmap.NamespacedId`；`Iris.destroyEverything()` 为 private static；`DimensionId.OVERWORLD` 是 `NamespacedId` 静态字段；`CommonUniforms.generalCommonUniforms(UniformHolder, FrameUpdateNotifier, PackDirectives)`；`IrisSamplers.addCompositeSamplers(SamplerHolder, RenderTargets)`；`pipeline/SodiumTerrainPipeline.class` 存在 | `javap -p` 直接读取上述 jar |
| 桥接层实际依赖面 | `client/render/ShaderpackBridge.java:78-217`（反射 `Iris.isPackInUseQuick`、`getCurrentPackName`、`DimensionId.OVERWORLD`、`UniformHolder.uniform1f/1i/3f`、`SamplerHolder.addDynamicSampler(IntSupplier,String[])`） |
| 5 个 Oculus mixin 目标 | `mixin/client/OculusUniformsMixin.java`（`CommonUniforms`）、`OculusSamplersMixin.java`（`IrisSamplers`）、`OculusFlightPipelineMixin.java`（`Iris.destroyEverything` / `Iris.getCurrentDimension`）、`OculusTerrainPatchMixin.java`（`pipeline.SodiumTerrainPipeline`，`TransformPatcher.patchSodium` 9 参）、`OculusCameraHistoryMixin.java`（`uniforms.CameraUniforms$CameraPositionTracker`） |
| 自定义 core shader 与 uniform 集合 | `src/main/resources/assets/immersiveastra/shaders/core/{orbit_sky,orbit_surface,rocket_plume}.json`；`client/render/OrbitShaders.java:30-36`（`RegisterShadersEvent` + `ShaderInstance`） |
| 天空/大气走 `DimensionSpecialEffects` + 事件 | `client/render/AltitudeVisuals.java:24-26,41,48,129,158,209-222`（`RegisterDimensionSpecialEffectsEvent`、`RenderLevelStageEvent.Stage.AFTER_SKY`、`ViewportEvent.ComputeFogColor/RenderFog`、`RenderSystem.setShader/setShaderTexture`） |
| 立即模式绘制 | `client/render/AtmosphereRenderer.java:143-150`（`RenderSystem.setShader` + `Tesselator.getBuilder().begin(QUADS, POSITION)`） |
| 光影包补丁锚点 | `tools/install_rocket_shader.py:164-229`（`#include "/lib/uniforms.glsl"`、`/*DRAWBUFFERS:054*/`、cloud fade 行、`#ifdef OVERWORLD #include "/lib/rocket/rocket_atmosphere.glsl"`） |
| 包内程序集 | `unzip -l RocketFlow_ROCKET.zip`：`shaders/program/composite{1..7}.glsl`、`deferred1`、`final`、`gbuffers_*`、`shadow`、`shadowcomp`、`dh_terrain/dh_water`；`shaders/dimension.properties`（`world0=*`，only nether/end 特判） |
| AssimpLoader 版本门控 | `assimploader-1.20.1-1.0.0-forge.jar!/cn/minerealms/assimploader/mixin/iris/OculusProgramMixinPlugin.class` 常量池含 `oculus`/`1.8.0`/`iris`/`1.8.12`/`1.8.12+`/`1.8.12-`，目标 `net.irisshaders.iris.gl.program.Program` |
| AssimpLoader 渲染 API 面 | `render/base/BaseAssimpRenderer`：`PoseStack`/`VertexConsumer`/`MultiBufferSource`/`RenderType`/`ForgeConfigSpec`；`render/AssimpRenderTypes`：`RenderType$CompositeState$CompositeStateBuilder`、`RenderStateShard$*StateShard`、`VertexFormat$Mode` |
| AssimpLoader mixin 配置已含 NeoForge 分支 | `mixins.assimploader.json` / `mixins.iris_compat.json`：`//? if neoforge` 分支使用 `"compatibilityLevel": "JAVA_21"`，注释写明 “NeoForge 21.1 runs on Java 21 … class-file version 65” |

### 2.2 外部证据（URL / 版本 / 日期）

1. **Iris 不支持 Forge；Oculus 止于 1.20.1** — CurseForge 官方 FAQ：“Iris 不支持任何版本的 Forge，支持 Fabric/Quilt 自 1.16、NeoForge 1.21.1 及以上；Forge 1.20.1 及以下用非官方 Oculus”。
   https://blog.curseforge.com/iris-shaders-frequently-asked-questions/
2. **Iris 1.8 = 1.21/1.21.1 的正式方案，配 Sodium 0.6** — “Iris 1.8 and Sodium 0.6 are now out of beta … support for NeoForge and the Fabric Rendering API”，Iris 1.8.0+1.21.1-neoforge，必装 Sodium。
   https://modcraft.tv/version.php?id=iris-shaders&version=S793sibh （Iris 1.8 Beta 1 说明另见 https://bbsmc.net/mod/iris/version/1.8.0-beta.1+1.21-neoforge ，2024-11-27 发布）
3. **1.21.1 的 Iris 版本线** — Modrinth/CurseForge：(a) `1.8.12+1.21.1-neoforge`（约 4.0M 下载）；(b) `1.8.14-beta.1+1.21.1-neoforge`，2026-06-13，“Updates to Sodium 0.8”。1.9.x 起只覆盖 1.21.5+，**1.21.1 停在 1.8.12/1.8.14-beta.1**。
   https://battlemetrics.ru/en/mods/iris/version/1.8.14-beta.1%2B1.21.1-neoforge ； https://www.curseforge.com/minecraft/mc-mods/irisshaders/files/8242804/dependencies ；列表页 https://www.curseforge.com/minecraft/mc-mods/irisshaders/files/all?page=1&pageSize=20&gameVersionTypeId=6
4. **Sodium 0.6.0 首个多加载器版本（含 NeoForge 1.21.1），原生 FRAPI** — 2024-11-17，`sodium-neoforge-0.6.0+mc1.21.1.jar`，“first multi-loader release for both NeoForge and Fabric … Indium no longer necessary”。
   https://www.curseforge.com/minecraft/mc-mods/sodium/files/5909717 ； https://modrinth.com/project/AANobbMI/version/Ci7BTU2N
5. **Embeddium 已停止更新，且无 Forge 1.21** — “Embeddium's builds have stopped on all three loaders … Forge builds: up to 1.20.2, then stopped；Fabric at 1.20.6；NeoForge at 1.21.4”，读取日 2026-11-26。Modrinth 兼容列表含 “1.21–1.21.1”（NeoForge），故 1.21.1 NeoForge 有构建，但**版本号本文未核实**。
   https://minecrafthub.io/articles/sodium-vs-embeddium ； https://www.modrinth.com/mod/embeddium
6. **NeOculus（Oculus 的非官方 NeoForge 1.21+ 分支）** — Modrinth `ndV543Q3`，1.21.1，Latest `NeOculus 1.8.7`（2025-07-19）；CurseForge 依赖页标注 **Required Dependency: Embeddium**，内嵌 Swaying Garden、Accelerated Rendering。
   https://www.curseforge.com/minecraft/mc-mods/neoculus/relations/dependencies ； https://www.mado-hosting.com/minecraft-mods/neoculus ； https://mcfuns.net/zh-CN/mods/ndV543Q3/neoculus
7. **NeoPoculus（NeOculus 分支，1.21.1 NeoForge，2.2.8，2026-08-07，做 Sodium/Embeddium 交叉兼容）**
   https://www.curseforge.com/minecraft/mc-mods/neopoculus/files/8596152
8. **Iris 1.21.1 分支源码（注入点签名核验，branch `1.21.1`，路径 `common/src/main/java/…`）**
   - `Iris.java`：`public static boolean isPackInUseQuick()`、`public static String getCurrentPackName()`、`private static void destroyEverything()`、`public static NamespacedId getCurrentDimension()`；导入 `iris.shaderpack.DimensionId` 与 `shaderpack.materialmap.NamespacedId`；日志串 `enableShaders is set to false in iris.properties`。
     https://raw.githubusercontent.com/IrisShaders/Iris/1.21.1/common/src/main/java/net/irisshaders/iris/Iris.java
   - `uniforms/CommonUniforms.java`：`public static void generalCommonUniforms(UniformHolder uniforms, FrameUpdateNotifier updateNotifier, PackDirectives directives)`（3 参，与 Oculus 1.8.0 完全一致）。
     https://raw.githubusercontent.com/IrisShaders/Iris/1.21.1/common/src/main/java/net/irisshaders/iris/uniforms/CommonUniforms.java
   - `samplers/IrisSamplers.java`：`addCompositeSamplers(SamplerHolder, RenderTargets)`；`addDynamicSampler(IntSupplier, String…)` 重载存在。
     https://raw.githubusercontent.com/IrisShaders/Iris/1.21.1/common/src/main/java/net/irisshaders/iris/samplers/IrisSamplers.java
   - `gl/uniform/UniformHolder.java`：`uniform1f(freq,String,DoubleSupplier)`、`uniform1i(freq,String,IntSupplier)`、`uniform3f(freq,String,Supplier<Vector3f>)` 均存在 → 桥接层反射可解析。
     https://raw.githubusercontent.com/IrisShaders/Iris/1.21.1/common/src/main/java/net/irisshaders/iris/gl/uniform/UniformHolder.java
   - `uniforms/CameraUniforms.java`：内部类 `CameraPositionTracker` 仍含 `currentCameraPosition`、`currentCameraPositionUnshifted` 与 `update()`（listener 注册），语义含 `WALK_RANGE=30000` 平移。
     https://raw.githubusercontent.com/IrisShaders/Iris/1.21.1/common/src/main/java/net/irisshaders/iris/uniforms/CameraUniforms.java
   - `pipeline/transform/TransformPatcher.java`：`patchSodium(String name, String vertex, String geometry, String tessControl, String tessEval, String fragment, AlphaTest alpha, Object2ObjectMap<String,String> textureMap)` — **8 参，无 `ShaderAttributeInputs`**。
     https://raw.githubusercontent.com/IrisShaders/Iris/1.21.1/common/src/main/java/net/irisshaders/iris/pipeline/transform/TransformPatcher.java
   - `pipeline/` 目录清单：仅 CompositePass / CompositeRenderer / CustomTextureManager / FinalPassRenderer / IrisRenderingPipeline / PipelineManager / ShaderRenderingPipeline / VanillaRenderingPipeline / WorldRenderingPhase / WorldRenderingPipeline + fallback/programs/transform 子目录，**无 `SodiumTerrainPipeline`**；`compat/sodium/` 只有 `config/`、`mixin/`。
     https://github.com/IrisShaders/Iris/tree/1.21.1/common/src/main/java/net/irisshaders/iris/pipeline ； https://github.com/IrisShaders/Iris/tree/1.21.1/common/src/main/java/net/irisshaders/iris/compat/sodium
9. **Iris 1.8 对光影包的行为变更（1.21.1 同源）** — Iris 1.8 Beta 4 变更：“Block ID's are now unsigned excluding -1（可能破坏少量包）”“新增 shadow_cutout / shadow_translucent / shadow_entities / shadow_block / shadow_solid”“包可关闭星空与天空”；Iris 1.8 Beta 1 增加标签支持、DH 2.2 支持。
   https://www.curseforge.com/minecraft/mc-mods/irisshaders/files/5726473/dependencies
10. **1.21.1 桥接/事件侧事实** — NeoForge 1.21.1 最新 `21.1.266`（2026-11-12），要求 Java 21 或更高，否则 `class file version 65.0` 错误；Forge 线：1.21.1=52.0.47、1.21=51.0.33。
    https://mcjarhub.com/jar/neoforge/1.21.1 ； https://ginsway.github.io/40db92df5e5f/
11. **1.21.2 才是渲染管线断点** — （a）core shader 路径由 `assets/*/shaders/core/*.vsh` 改为 `assets/*/shaders/*.vsh`（旧 JSON 需补 `core/` 前缀）
    https://lonedev.gitbook.io/old-wiki/faq/failed-to-load-required-shader-programs
    （b）`ShaderInstance → CompiledShaderProgram`、`Program/Effect/Shader` 合并、`RenderSystem.setShader` 改收 `CompiledShaderProgram`、`ItemBlockRenderTypes#getRenderType` 去掉 boolean、新增 `SkyRenderer`（implements AutoCloseable）、`ChunkOffset→ModelOffset` 等
    https://github.com/The-Stray-Moon/MobChatter/blob/main/docs/version-differences/05-1.21.1-to-1.21.2/04.md
    （c）24w40a（1.21.2 第 8 个快照，2024-10-02）infobox 标注最低 Java SE 21
    https://fr.minecraft.wiki/w/Édition_Java_24w40a
12. **1.21.4 物品模型入口变更** — 资源格式 44 / 24w45a：`models/item/*.json` 隐式消费改为 `items/*.json` 显式定义，`overrides` 整套删除（→ `condition/select/range_dispatch`）。
    https://github.com/Dainsleif233/ViaResourcePack/blob/master/docs/research/migration-gaps.md
13. **1.21.5 再重构** — `RenderPipeline` JSON、`GpuDevice`/`RenderPass`、后处理 JSON 去掉 `program` 改 `vertex_shader/fragment_shader` 且 uniform 必须带 `type`。
    https://github.com/The-Stray-Moon/DreamWorld/blob/main/docs/version-differences/07-1.21.4-to-1.21.5/11.md

### 2.3 未找到证据 / 检索受限

- **未找到** Iris 1.8.x 是否仍完整支持 RocketFlow 使用的 `profile.*`、`screen.*`、`sliders=`、`#ifdef MC_OS_MAC` 预处理组合的官方变更说明 → 视为“需实机验证”。
- **未找到** `shadowDistance` 作为包内 profile 行在 Iris 1.8 是否仍生效：1.8.14 已把 shadow distance / color space 迁到 Sodium 配置（`config/iris.properties` 只剩 `shaderPack/enableShaders/enableDebugOptions/...`）。Oculus 1.8.0 的 `IrisConfig` 常量池里仍有 `maxShadowRenderDistance`、`colorSpace`，说明 1.8.0 时代尚在 properties 内。
  https://github.com/TinorNoah/Lead-and-Leylines/blob/main/docs/mods/performance.md （“Seven legacy keys pinned to Iris 1.8.14-beta.1 … moved shadow distance and colour space into Sodium's config”）
- **未核实** Oculus 1.20.1 的配置文件确切文件名（`config/oculus.properties` vs `iris.properties`）：`IrisConfig` 常量池中不含文件名，由调用方拼装。**Iris 1.8.x 侧明确为 `config/iris.properties`**（`Iris.java` 日志串）。
- **未核实** NeoForge 21.1 是否保留 `RegisterShadersEvent`、`RegisterDimensionSpecialEffectsEvent`、`RenderLevelStageEvent.Stage.AFTER_SKY`、`ViewportEvent.ComputeFogColor/RenderFog` 的具体包名与签名（本次未取到 NeoForge 源码/文档证据）→ 标“需实机/源码核对”。
- **未核实** Embeddium 的 1.21.1 NeoForge 具体版本号（Modrinth 只显示兼容区间 1.21–1.21.1）。
- 检索限制：CurseForge/Modrinth 页面仅通过搜索结果摘要获得，未直接抓取文件清单；GitHub raw/API 可访问（WebFetch 正常），但仓库树接口对大目录会截断。

---

## ③ 迁移风险清单

### P0（阻塞，必须先处理）

| # | 风险 | 触发点 | 处理 |
|---|---|---|---|
| R1 | **Forge 1.21/1.21.1 无 Oculus**：`libs/oculus-mc1.20.1-1.8.0.jar` 在 1.21 无对应物，`ShaderpackBridge` 全部反射降级为 no-op，RocketFlow 的 `rocket*` uniform 与 `rocketTerrain` 采样器永不注册 | `ShaderpackBridge.java:21-23,78-100` | 目标加载器改 **NeoForge 21.1.x**；依赖换 Iris 1.8.12 / 1.8.14-beta.1（+Sodium 0.6/0.8），或走 NeOculus+Embeddium 备线。`Class.forName("net.irisshaders.iris.Iris")` 在两方案中都成立（同包名） |
| R2 | **`OculusTerrainPatchMixin` 目标类消失**：`net.irisshaders.iris.pipeline.SodiumTerrainPipeline` 在 Iris 1.8 的 `pipeline/`、`compat/sodium/` 中均不存在 | `mixin/client/OculusTerrainPatchMixin.java:23` | 删除该 mixin 或重写（Sodium 0.6 的地形程序编译路径已改）；`@Pseudo` 使其“静默跳过”，但功能（`terrainPatchReuses` 统计/复用）丢失。**注意**：一旦目标类同名但 `patchSodium` 变成 8 参，`@Redirect` 会因 `defaultRequire:1` 硬崩 → 迁移时必须显式移除 |
| R3 | **mixin 兼容级别**：`immersiveastra.client.mixins.json` 为 `JAVA_17`，1.21.1 目标类为 class file 65 | `src/main/resources/immersiveastra.client.mixins.json` | 改 `JAVA_21`（AssimpLoader 的 neoforge 分支已给出同样写法，可照抄） |
| R4 | **Embeddium 依赖与 rubidium 兼容 id 消失**：`rubidium 0.7.1` 桩、`mixinextras-forge-0.3.5` 只为 Forge 1.20.1 生态服务；1.21 生态是 Sodium 原生 | `libs/embeddium-0.3.31+mc1.20.1.jar` | 移除 Embeddium/rubidium 假设；若保留 Oculus 语义则换 NeOculus（其强制 Embeddium，版本需按 1.21.1 构建确认） |

### P1（功能错误，需改写）

| # | 风险 | 触发点 | 处理 |
|---|---|---|---|
| R5 | `Iris.getCurrentDimension()` 返回 `NamespacedId`（Oculus 1.8.0 与 Iris 1.8.x 相同）→ 现有 `sharedPipelineDimension()` 逻辑可沿用；但**若未来某分支改回 `DimensionId` 枚举或改签名**，`CallbackInfoReturnable<Object>` + 调用点 `checkcast` 会 CCE | `OculusFlightPipelineMixin.java:20-27`、`ShaderpackBridge.java:88-100` | 运行时按 `Iris.getVersion()` 分支返回 `NamespacedId`/`DimensionId`，并加 try/catch |
| R6 | `generalCommonUniforms` / `addCompositeSamplers` 注入点在 1.8.x 签名一致（已核），但它们是**内部 API**，任何小版本都可能改；且注入失败即 `defaultRequire:1` 崩溃 | `OculusUniformsMixin.java:11-20`、`OculusSamplersMixin.java:11-20` | 改为 `@Pseudo` + mixin **plugin** 做版本门（参照 AssimpLoader `OculusProgramMixinPlugin` 的 `oculus 1.8.0 / iris 1.8.12` 匹配逻辑），失败降级为“无光影提亮”而非崩溃 |
| R7 | 相机历史重投影依赖 `CameraPositionTracker` 私有字段；1.8.x 仍在，但新增 `WALK_RANGE` 平移与 `FrameUpdateNotifier` 时序，重投影可能与 shift 相互干扰 | `OculusCameraHistoryMixin.java:16-50` | 保留注入，但改为“按 delta 计算并夹紧”，增加 rebase 计数断言（现有 `cameraHistoryRebases` 已可做指标） |
| R8 | GLSL 侧 `block.properties` / `entity.properties` 面向 1.8 的“无符号 block ID、-1 例外”；pack 内数值 entity ID（50000+）与 52010/52011 自研实体映射需重校验 | `shaders/entity.properties`、`tools/install_rocket_shader.py:95-229` | 用 Iris 1.8 实机跑一遍 `entity.properties` 解析；`block.properties` 未发现负 ID（本地 grep 无命中），风险较低 |
| R9 | 1.8 新增 `shadow_*` 系列程序；若 pack 未提供，Iris 会回退，但 `shadowcomp`/`shadow` 的 `DRAWBUFFERS` 与 shadowcolor 索引行为已变（1.8 支持 `shadowcolor0..n` 与 `shadowcolorimg`） | `shaders/program/shadow.glsl`、`shadowcomp.glsl` | 实机对比阴影与 `shadowcolor` 通道；必要时显式声明 `shadowcolor0` |
| R10 | `shaders.properties` 的 `profile.*` 里写 `shadowDistance` 在 1.8.14 可能被 Sodium 配置覆盖 | `shaders.properties`（profile 行）、`tools/install_rocket_shader.py:83` | 实机确认；必要时改为在 `config/sodium-options.json`/Iris 设置里固定，并在文档中声明 |

### P2（1.21.2+ 才会命中，本阶段仅登记）

| # | 风险 | 依据 |
|---|---|---|
| R11 | `assets/immersiveastra/shaders/core/*.json` 路径需改为 `shaders/*` 或在 JSON 里补 `core/` 前缀 | 证据 2.2-11(a) |
| R12 | `ShaderInstance` → `CompiledShaderProgram`；`RegisterShadersEvent` 语义变化；`RenderSystem.setShader*` 改收 `ShaderProgram`；`setShaderTexture` 让位 `RenderPass`/`GpuTexture` | 证据 2.2-11(b)、2.2-13 |
| R13 | `RenderType.create`+`RenderStateShard`（`AssimpRenderTypes`）整体换成 `RenderPipeline`；自定义 uniform 不能在 RenderType 内设置 | 证据 2.2-13 |
| R14 | `DimensionSpecialEffects` 天空/云被 `SkyRenderer` + `LevelRenderer#getTransparencyChain` 取代 → `AltitudeVisuals.RocketEffects` 与 `RenderLevelStageEvent.Stage.AFTER_SKY` 挂钩要重写 | 证据 2.2-11(b) |
| R15 | 1.21.4 物品模型 `items/*.json` 化 → `AssimpModelItem`/`AssimpBakedModel`/`MaterialTextureGenerator` 需重写 | 证据 2.2-12 |
| R16 | `ResourceLocation` 构造、NBT→DataComponents、`StreamCodec` 网络等非渲染但同批次的 1.21 变更（属其他组） | 不展开 |

---

## ④ 最小可行迁移路径

**总原则：把目标钉死在 1.21.1 + NeoForge 21.1.x，不碰 1.21.2+。**

### 阶段 M0（0.5 天，不改源码，先证实）
1. 建 1.21.1 NeoForge 21.1.2xx 的 run 客户端，装 `Iris 1.8.12+1.21.1-neoforge` + `Sodium 0.6.x`（保守组合），跑原版 + RocketFlow_ROCKET 原包，确认：包能加载、`dimension.properties world0=*` 生效、composite/deferred/final 编译通过。
2. 单独核验 `config/iris.properties` 键位与 `shaders.properties` 的 `profile.*`/`screen=`/`sliders=` 是否被 1.8 正常解析；把结果补进本文 2.3。
3. 用 `Iris.getVersion()` 打日志，确认后续版本门控可用。

### 阶段 M1（1–2 天，依赖与骨架）
4. 移除 Embeddium/rubidium/mixinextras 假设；`mods.toml` 改为 NeoForge 依赖；包名 `net.minecraftforge.*` → `net.neoforged.neoforge.*`（含 `RegisterShadersEvent`、`RegisterDimensionSpecialEffectsEvent`、`RenderLevelStageEvent`、`ViewportEvent`；这些在 NeoForge 21.1 的确切类名/签名需按源码核对后落地）。
5. `immersiveastra.client.mixins.json` → `JAVA_21`；所有 mixin 目标在 1.21.1 编译期重映射核对（`handleRespawn`/`ensureRunningOnSameThread`/`Camera#setup`/`getProjectionMatrix` 等）。
6. `ShaderpackBridge`：`isPackInUseQuick`、`getCurrentPackName`、`DimensionId.OVERWORLD`（`NamespacedId`）确认可直接复用；加 `irisVersion()` 探测与 no-op 回退。

### 阶段 M2（2–3 天，光影 mixin 收敛）
7. 删除 `OculusTerrainPatchMixin`（或标注 `require=0` 并显式跳过），因为 `SodiumTerrainPipeline` 在 1.8 不存在、`patchSodium` 已 8 参；保留 `terrainPatchReuses` 指标但改由 Iris 自带缓存统计（无法统计时置 0 并记录）。
8. 为 `OculusUniformsMixin`/`OculusSamplersMixin`/`OculusFlightPipelineMixin`/`OculusCameraHistoryMixin` 加 **mixin plugin 版本门**（照搬 AssimpLoader 的写法：`oculus 1.8.0` 或 `iris 1.8.12`/`1.8.14`），并要求 `require=0`。
9. 相机历史：保留 `CameraPositionTracker` 注入，但加 `WALK_RANGE` 交互断言；以 `cameraHistoryRebases` 与视觉连续性做验收。

### 阶段 M3（1 天，GLSL/包侧）
10. `tools/install_rocket_shader.py` 重跑锚点校验（`#include "/lib/uniforms.glsl"`、`/*DRAWBUFFERS:054*/`、cloud fade 行）；在 Iris 1.8 下确认 anchor 仍唯一。
11. `rocket_atmosphere.glsl` / `rocket_terrain.glsl` **无需按 1.21.2 规范改写**（1.21.1 管线未变）；只需按 1.8 的 `shadowcolor`/`shadow_*` 语义补声明，并复核 `entity.properties` 数值 ID。

### 阶段 M4（实机验收）
12. 必测项：地形贴图采样（`rocketTerrain`/`rocketWorldTerrain`）、`AstraSceneActive` 站点场景、飞行 handoff 无拖影/无跳变、真空无云无雾、喷流不被晚期大气覆盖、阴影无近处黑块。
13. 记录 `uniformRegistrations`、`terrainPatchReuses`（预期为 0）、`cameraHistoryRebases` 三项指标与截图，作为"shader 已验证"的唯一凭据。

### 明确不建议
- **不建议**直接跳 1.21.2/1.21.4：core shader 路径、`CompiledShaderProgram`、`RenderPipeline`、`SkyRenderer` 四重断点叠加（R11–R15），成本远高于收益，且 Iris 在 1.21.2+ 的版本线（1.9.x）与 1.21.1 不共享补丁路径。
- **不建议**保留 Forge 52.x 作为目标：光影链在 Forge 1.21 无官方实现，等同于放弃 RocketFlow 全部能力。
