# 08 · Astra 自身 Java 源码 API 面与 1.21 迁移破坏点（本地审计）

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计对象：`forge-1.20.1-47.4.29-mdk/src/main/java`，272 个 `.java`
- 审计日期：2026-12-12
- 方法：全量 grep/正则扫描 + 42 个 Mixin 类注解解析 + 抽样读源码；外部结论引用第 7 组（07-platform-migration.md）
- 只读审计，未修改任何源码

## ① 总览

| 指标 | 数值 |
|---|---|
| Java 文件 | 272 |
| `@Mixin` 类 | 42（client 15 / vehicle 2 / gcyr 11 / launch 12，另有 2 个在 client 包但属 vehicle 配置） |
| Mixin 配置 | 4：`immersiveastra.client/vehicle/gcyr/launch.mixins.json`，全部 `compatibilityLevel=JAVA_17`、`injectors.defaultRequire=1` |
| Forge API 引用点 | 约 480 处（eventbus 44、Mod 40、ForgeRegistries 31、TickEvent 26、Dist 18、IEventBus 17、RegistryObject 16、FluidStack 16、ModList 13、RegisterCommandsEvent 13、NetworkHooks 10、ClientPlayerNetworkEvent 10、DeferredRegister 9、ItemStackHandler 9、SimpleChannel 6、PacketDistributor 5、NetworkRegistry 5、ForgeConfigSpec 4、ForgeChunkManager 3、ITeleporter 3、FMLJavaModLoadingContext 2、DistExecutor 2） |
| 第三方 API 引用 | GTCEu 388 处/64 文件；LDLib 36/11；Mixin 197/43；GCYR 约 20 处；AssimpLoader 4 类；Orekit/Hipparchus 约 20 处 |
| 高风险的 1.21 原版类 | `ResourceLocation` 72 文件/316 次、`CompoundTag` 50/323、`getOrCreateTag` 11/18、`PortalInfo` 3/20、`changeDimension` 3/5、`PoseStack` 16/71、`RenderType` 5/18、`LevelRenderer` 5/11、`ServerGamePacketListenerImpl` 3/9 |

结论概要：**自研仿真/任务逻辑（Orekit 天体、轨道、任务状态机、电梯、采矿、遥测计算）与 MC 版本弱耦合，可基本原样保留；破坏集中在四层：跨维度传送、网络、注册表/物品 NBT、渲染/Mixin 目标。**

## ② 分类 API 破坏点清单

| 类别 | 位置（文件/类） | 1.20.1 API | 1.21 对应物 | 改动量 | 证据/置信度 |
|---|---|---|---|---|---|
| 跨维度传送（**最高风险**） | `transition/FlightTeleporter.java:12,27`、`transition/FlightTransferCoordinator.java:242,250`、`lunar/SpaceTransit.java:21,30`、`hv/HvRocketEntity.java:389` | `net.minecraftforge.common.util.ITeleporter#getPortalInfo` + `Entity#changeDimension(ServerLevel, ITeleporter)` + `PortalInfo(pos,vel,yaw,pitch)` | 原版 1.21 改为 `Entity#changeDimension(DimensionTransition)`；`PortalInfo` 被 `DimensionTransition` 取代；`ITeleporter` 在 NeoForge 1.21 无一对一等价 hook | **高**：4 文件重写入口，且 Astra 的有界预载/Ready 握手依赖交接时序，必须重做时序验证 | 07 组：DimensionTransition/Primer [官方推荐] |
| 网络通道 | `network/**`（SimpleChannel 6 文件）、`PacketDistributor` 5、`NetworkRegistry` 5、`NetworkDirection`、`NetworkHooks` 10 | `SimpleChannel` + `NetworkRegistry.ChannelBuilder` + `PacketDistributor.PLAYER.with(...)` | NeoForge：`RegisterPayloadHandlersEvent` + `PayloadRegistrar` + `CustomPacketPayload`/`StreamCodec`；Forge 1.21：`PacketDistributor` 变 record、`with(T)` | **高**：所有包需改 `CustomPacketPayload` 记录类 + StreamCodec；握手版本改 `registrar("1")` | 07 组 [官方] |
| 注册表 | 31 处 `ForgeRegistries`、16 处 `RegistryObject`、9 处 `DeferredRegister` | `ForgeRegistries.X.getValue/getValue`、`RegistryObject<T>` | `BuiltInRegistries.X.get`、`NeoForgeRegistries`、`DeferredHolder<T,R>` | 中：机械替换，但 `RegistryObject` 语义（`get()` vs `value()`）需逐处核对 | 07 组 [官方] |
| 物品 NBT | `CompoundTag` 50 文件/323 次、`getOrCreateTag` 11/18 | `stack.getOrCreateTag().getInt(...)`、`stack.getTag()` | 1.20.5+ Data Components：`DataComponentType` + `get/getOrDefault/set`；自定义组件需 `persistent(Codec)` | **高**：所有装备/火箭部件/研究数据的 NBT 读写要改成组件；旧存档需 DataFixer/迁移 | 07 组 [官方] |
| 能力系统 | `capabilities.Capability/ICapabilityProvider/LazyOptional`、`GTCapability`、`IFluidHandler` | Forge `LazyOptional` + provider 实现于对象自身 | NeoForge 拆为 Data Attachments + `Block/Entity/ItemCapability` + `RegisterCapabilitiesEvent`；`ICapabilityProvider` 同名不同义 | 高：涉及流体/能量/物品交互的机器与装备 | 07 组 [官方] |
| 事件总线 | 44 处 `@SubscribeEvent`、17 处 `IEventBus`、`MinecraftForge.EVENT_BUS` | `net.minecraftforge.eventbus.api.*` | `net.neoforged.bus.api.*`；`@Cancelable`→`ICancellableEvent`；`Event.Result` 1.20.6 移除（`LivingFallEvent` 等结果语义变化） | 中：包名+少量语义 | 07 组 [官方] |
| 客户端 dist | `DistExecutor` 2、`FMLJavaModLoadingContext` 2、`FMLEnvironment/FMLLoader` | `DistExecutor.unsafeRunWhenOn`、`FMLJavaModLoadingContext.get().getModEventBus()` | `DistExecutor` 在 NeoForge 21.0 移除；构造器注入 `IEventBus`/`Dist`；`@Mod(dist=Dist.CLIENT)` | 中：入口与客户端初始化需重排 | 07 组 [官方] |
| 区块强制加载 | `ForgeChunkManager` 3 文件/10 次 | `ForgeChunkManager.forceChunk/requestTicket` | NeoForge 1.21 用原版 `Ticket`/`ChunkLevel`/`TicketType` 体系；Forge 1.21 仍保留 ForgeChunkManager（需按目标平台确认） | 中高：Astra 的“有界目标区块预载”逻辑需重写为 Ticket API | 07 组 + 本地 |
| 配置 | `ForgeConfigSpec` 4、`ModConfigEvent` 2 | `ForgeConfigSpec.Builder` | NeoForge 保留 `ModConfigSpec`（包名 `net.neoforged.neoforge.common.ModConfigSpec`）；Forge 1.21 仍 ForgeConfigSpec | 低：改 import/类型名 | 07 组 |
| 原版资源定位 | `ResourceLocation` 72 文件/316 次 | `new ResourceLocation(...)` | 1.21 构造器私有：`fromNamespaceAndPath`/`parse`/`tryParse` | 中：全量替换构造点 | 07 组 [官方] |
| 渲染 | `PoseStack` 16/71、`RenderType` 5/18、`LevelRenderer` 5/11、`RegisterShadersEvent`、`RenderLevelStageEvent`、`ChunkRenderTypeSet` | Forge/原版 1.20.1 渲染事件与 `RenderType` | 1.21.1 仍大体可用（`RenderLevelStageEvent`、`RegisterShadersEvent` 保留）；1.21.2+ 才有 `RenderPipeline`/`CompiledShaderProgram` 大改 | 低–中（锁定 1.21.1） | 06 组 |
| 维度/天空 | `Level`/`Biome`/`ClientLevel` Mixin、`RegisterDimensionSpecialEffectsEvent` | Forge 维度特效注册 | NeoForge 1.21 事件改名/包名变化（`RegisterDimensionSpecialEffectsEvent` 仍存在，需核对包名） | 中 | 07 组 + 06 组 |

## ③ Mixin 目标清单与失效风险

### 原版目标（remap 生效，1.21 需逐一核对方法签名）

| Mixin | 目标 | 风险 |
|---|---|---|
| FlightHandoffMixin / FlightPayloadOrderMixin / PreparedFlightConnectionMixin | `ClientPacketListener` | **高**：1.21 网络/配置阶段重构，方法名与调用链变化 |
| FlightPacketBarrierMixin | `PacketUtils` | 高：`BlockableEventLoop.executeIfPossible` 目标仍在，但混淆名 `m_131363_` 硬编码（SRG），NeoForge 1.21 无 SRG → **必改** |
| FlightLevelHandoffMixin | `Minecraft` | 中 |
| FlightVehicleHandoffMixin | `ClientLevel` | 中 |
| PreparedChunkLightMixin | `ClientChunkCache` | 中 |
| RocketCameraMixin | `Camera` | 中（相机 setter 签名） |
| RocketProjectionMixin | `GameRenderer` | 中 |
| StationRenderMixin | `EntityRenderDispatcher` | 中 |
| MeshMovementMixin / OrbitalGravityMixin | `Entity` | 中（`setDeltaMovement`/travel 链） |
| MeshSupportMixin / StationPacketMixin / OrbitalMovementListenerMixin | `ServerGamePacketListenerImpl` | 高（1.21 移动包校验重构） |
| ElevatorSneakMixin | `Player` | 低 |
| VacuumWeatherMixin / VacuumPrecipitationMixin | `Level` / `Biome` | 中 |
| FormedCasingMixin | `BlockBehaviour.BlockStateBase` | 低 |
| StationTrackingMixin | `ChunkMap$TrackedEntity` | 中 |
| RegistryLookupCacheMixin | `RegistryOps$1`（匿名类） | **高**：匿名内部类序号在 1.21 可能变化，且目标方法为 `Map.computeIfAbsent` 通配 |
| AstralFocalChunkMixin | `MinecraftServer.execute` | 低（但依赖 AstralSorcery 1.21 存在） |

> 注：`FlightPacketBarrierMixin` 里出现 `m_131363_`、`m_201446_` 两个 SRG 名；NeoForge 1.21 全 Mojang 名，SRG 硬编码 mixin 必须改写或删除。这是**确定性破坏点**。

### 第三方目标

| Mixin | 目标 | 1.21 状态 |
|---|---|---|
| OculusUniformsMixin | `net.irisshaders.iris.uniforms.CommonUniforms` | 06 组核实 Iris 1.8.12 签名基本一致，可复用（改包名/配置） |
| OculusSamplersMixin | `iris.samplers.IrisSamplers` | 同上 |
| OculusFlightPipelineMixin | `iris.Iris` | 同上 |
| **OculusTerrainPatchMixin** | `iris.pipeline.SodiumTerrainPipeline` | **类已不存在** → 必须删除，否则 `defaultRequire=1` 硬崩（06 组证据） |
| OculusCameraHistoryMixin | `iris.uniforms.CameraUniforms$CameraPositionTracker` | 中（内部类名需核对） |
| RocketScannerMachineMixin | GCYR `RocketScannerMachine` | GCYR 1.21 分支 0.2.4 仍存在（03 组） |
| RocketEntityLaunchMixin | GCYR `RocketEntity` | 存在，方法 `startRocket/goToDestination` 同名（03 组） |
| CabinOxygenMixin | `EntityOxygenSystem` | 存在（`oxygenTick`） |
| CabinTemperatureMixin | `EntityTemperatureSystem` | 存在 |
| **RocketGravityMixin** | GCYR `RocketGravity` | **类已删除** → 必须删除/重写（03 组） |
| GcyrOrePropertyMixin | `GCYRMaterials` | 包名上提：`common.data.material` → 需改 targets |
| GtcaFoundationRecipeMixin / GtcaPropyneRecipeMixin | GTCA `SpaceInfrastructureRecipes` / `ChemicalRecipes` | GTCA 无 1.21 → 失效（01/10 组） |
| GtnnNaquadahReactorRecipeMixin | GTNN `NaquadahReactor` | GTNN 1.21 仅 1.0.8b，类可能不存在 → 失效 |
| PollutionLegacyGcyrFuelMixin | Pollution `GCYRRocketFuels` | Pollution 无 1.21 → 失效 |
| StationRecipeLogicMixin | GTCEu `RecipeLogic` | GTCEu 1.21 存在，但 trait 包移动（01 组） |
| StationHatchAppearanceMixin | GTCEu `MetaMachineBlock` | 存在 |
| StationHatchModelMixin | GTCEu `MachineModel` | 1.21 GTCEu 8.0 改 ModularUI/模型可能变 → 需核对 |
| AstralFocalChunkMixin | AstralSorcery `FocalPointManager` | Astral Sorcery 1.21.1 2.0.3 保留（04 组） |

## ④ 可保留 vs 必须重写

**可基本原样保留（自研、与 MC 版本弱耦合）**
- `core/celestial/**`（Orekit 星历、光照、自转）、`rocket/OrbitalNavigation.java`（Orekit 轨道机动）
- `core/progression/**`、`core/resource/**`、`core/feature/**`、`core/body/**`（纯数据/状态机）
- `launch/physics/**`（扫掠三角形碰撞）、`elevator/**` 的几何/行程计算
- `station/**` 的站体/服务/科学数据模型（非注册部分）
- `telemetry/**` 的计算与布局
- `terrain/**` 的主世界采样/缓存（除区块 API 调用点）
- 所有 spacecraft/assimp JSON 解析（Gson，自研格式）

**必须重写/大改**
1. `transition/**`（4 文件）：ITeleporter/PortalInfo → DimensionTransition；有界预载握手时序重验
2. `network/**`（6+ 文件）：SimpleChannel → PayloadRegistrar/StreamCodec
3. 全部 `ForgeRegistries`/`RegistryObject`/`DeferredRegister` 调用点（31/16/9）
4. 全部物品 NBT（`CompoundTag` 323 次、`getOrCreateTag` 18 次）→ Data Components + 旧存档迁移
5. 能力/流体交互（`LazyOptional`、`IFluidHandler`、`GTCapability`）
6. `ForgeChunkManager` 预载 → 原版 Ticket/ChunkLevel
7. `FlightPacketBarrierMixin`（SRG 名）、`RegistryLookupCacheMixin`（匿名类）、`OculusTerrainPatchMixin`（类删除）、`RocketGravityMixin`（类删除）
8. 4 个 mixin 配置 `compatibilityLevel` → `JAVA_21`

## ⑤ 迁移工作量分级

| 级别 | 内容 | 估计 |
|---|---|---|
| P0 阻塞 | 加载器/构建链（07 组）、跨维度传送、Data Components、网络 | 决定项目能否启动，无法绕过 |
| P1 高 | 注册表/能力/区块 Ticket、GCYR 后端适配、Mixin 目标修复 | 逐模块重写 + 实机验证 |
| P2 中 | 渲染事件、相机/投影、维度特效、配置 | 多为包名/签名替换 |
| P3 低 | Orekit/自研仿真、数据模型、JSON 解析 | 原样迁移，仅回归测试 |

> 结论：**代码层不是“改 import 就能过”的迁移**；真正的成本在跨维度交接（Astra 的核心卖点）与物品数据组件化，两项都需要重做运行时验证，而非编译通过即可。
