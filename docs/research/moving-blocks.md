# 可活动方块结构技术调研

核对日期为 2026-12-14。版本以作者的 Modrinth 发布记录为准，源码固定到发布标签或提交。本文依据源码、发布说明和项目现有代码，未启动游戏，也没有实测模组互操作或性能。

**建议先实现 Astra 自己的受控方块结构。首个场景选同维度、低速、固定路线的船坞转运台。** 运动中支持站立、少量已知交互点和随行货舱，到站后才与世界中的 GT 端口交换货物。Create 提供成熟的结构快照与行为适配范例。只有玩法确实需要船体自由飞行或航行中施工时，再分别评估 Forge 的 Valkyrien Skies 和 NeoForge 的 Sable。

## 版本、依赖与许可

| 项目 | 官方发布与 Astra 的对应关系 | 许可 |
| --- | --- | --- |
| Valkyrien Skies 2 | 2.4.11 有 MC 1.20.1 Forge、Fabric 发行。Forge 可列入 Astra 1.20.1 候选。作者的正式发布记录未列 1.21.1 NeoForge。VS 本体提供引擎，Eureka 等附属提供生存玩法。 [Forge 发布][vs-version] · [官方项目][vs-project] | 发布页标注 LGPL-3.0-only。若分发或修改，按实际打包组件逐项核对许可与声明，尤其是单独引入的 `vs-core` 和物理后端。 [VS 许可][vs-license] · [Forge 构建][vs-build] |
| Create 本体 | MC 1.20.1 Forge 为 6.0.8，MC 1.21.1 NeoForge 为 6.0.10。本文 Contraption 源码锚定 1.21.1 的 6.0.10，Forge 原型需复查对应版本的接口。 [1.20.1 发布][create-forge] · [1.21.1 发布][create-neo] | `src/main/resources/assets/` 保留权利，其余文件为 MIT，采用代码时保留版权与许可声明。 [6.0.8 许可][create-license-forge] · [6.0.10 许可][create-license] |
| Create Aeronautics / Simulated | Aeronautics 1.3.3 官方包为 MC 1.21.1 NeoForge，集成 Simulated、Aeronautics 与 Offroad 的玩法。其配置要求 Create ≥ 6.0.10、Sable ≥ 2.0.0 且 < 3.0.0。作者的发布页未列 Forge 1.20.1。 [Aeronautics 发布][aero-version] · [项目说明][aero-project] · [构建版本][aero-build] · [依赖声明][aero-deps] | Simulated Project 列出的三个模块素材目录保留权利，其余文件为 MIT。Sable 是单独依赖。 [Simulated Project 许可][aero-license] |
| Sable | 2.0.6 有 MC 1.21.1 NeoForge、Fabric 发行。NeoForge 原型可固定 Sable 2.0.6、Aeronautics 1.3.3、Create 6.0.10，然后以 Astra 整套依赖验证。 [Sable NeoForge 发布][sable-version] | Sable 采用 PolyForm Shield 1.0.0，条款包含对竞争用途的限制及再分发声明要求。评估调用、改造或分发时按实际用途逐项核对。原型优先走公开 API，并保持为可选依赖。 [Sable 许可][sable-license] · [开发者文档][sable-wiki] |

VS 2.4.11 源码锁定的开发 Forge 版本是 47.4.2，Astra 的目标是 47.4.29。VS Wiki 另有一条针对旧 beta 组合的 Forge 交互告警。应在 Astra 锁定版本上实测站立、放置、破坏和机器菜单。Aeronautics 1.3.3 发布说明仍列出 Iris 相关修复及一项关闭热气渲染的兼容调整。Astra 使用光影时应单列渲染回归。 [VS 构建配置][vs-versions] · [VS Wiki][vs-wiki] · [Aeronautics 1.3.3 更新说明][aero-version] · [Astra 版本说明](../../README.md)

## 方块在动的时候存在哪里

### Valkyrien Skies 2 在 Shipyard 中保留真实区块

- **装配和方块实体。** Shipyard 是同一世界中保留给船体的远坐标区块。装配器创建带 `chunkClaim` 的船，将方块搬到该区块范围，用结构模板和复制处理器搬运状态，清理原位的方块实体，再移除源方块。真实区块中的方块实体可以走相应的世界逻辑。装配阶段的复制钩子允许特定方块或船体附加数据处理坐标等状态。 [VS Wiki][vs-wiki] · [ShipAssembler][vs-assembly]
- **世界位姿和碰撞。** 船体有物理世界中的位置、旋转、速度和质量等刚体属性。区块送入 `vs-core` 形成地形体素更新，核心负责刚体与地形和船体间的碰撞。2.4.10 起发布说明列出 Jolt 作为可选后端。代码可确认 Minecraft 侧的体素入口和依赖边界，本文没有据此推断核心窄相、迭代次数或该版本默认后端。 [VS Wiki][vs-wiki] · [体素更新][vs-terrain] · [发布记录][vs-releases] · [Forge 构建][vs-build]
- **交互和乘员。** Minecraft 侧区分 Shipyard 方块坐标与玩家看到的世界坐标。射线入口处理船体，实体碰撞与站立跟随另有 Mixin 和 `EntityDragger`。箱子、菜单和第三方工具即使能在本地格点访问，也可能在距离判定、邻居查询或玩家位置检查时跨错坐标系。 [坐标变换][vs-transform] · [射线][vs-ray] · [实体碰撞][vs-entity] · [实体跟随][vs-drag]
- **同步与开销。** `ShipSavedData` 持久化船体物理管线。船块包仍通过区块更新路径发送，`ChunkMap` 补入正在追踪对应船块的玩家。位姿与区块数据承担不同职责。性能取决于追踪的区块、活动刚体、体素更新和实际运行的方块实体。2.4.11 曾修复连通性关闭后仍有卡顿及远坐标边界的视觉问题。 [船体持久化][vs-save] · [追踪船块][vs-track] · [发布记录][vs-releases]

### Create Aeronautics 的 Simulated 装配与 Sable 子世界

- **玩法装配。** Simulated 的装配器调用 `SimAssemblyHelper` 收集粘合结构，再调用 Sable `SubLevelAssemblyHelper.assembleBlocks`。合并范围内已有的 Create 机构时有先解体再纳入的分支。拆回世界时，装配器有速度限制、位置和旋转对齐门槛，并从直角偏航取回放朝向。转轴还可通过旋转约束连接刚体。螺旋桨轴承则扩展 Create 的机械轴承，同时实现 Sable 的螺旋桨回调接口，一艘船上可以同时使用两种运动机制。 [装配器][aero-assembler] · [装配入口][aero-assembly] · [旋转约束][aero-bearing] · [螺旋桨轴承][aero-propeller]
- **方块和物理。** Sub-level 的 `LevelPlot` 持有常规 `LevelChunk`。装配搬运方块状态与方块实体数据，目标方块实体重新加载数据。飞行器的世界位置由服务端保存的子世界位姿确定。Sable 物理系统维护质心和惯量，按可配置子步运行物理管线，默认物理管线使用 Rapier，包含原生体素碰撞相关实现。方块实体可运行多少原本的逻辑仍取决于具体的调用入口和兼容适配。 [Sable 项目说明][sable-project] · [子世界装配][sable-assembly] · [区块保存][sable-plot] · [物理子步][sable-physics] · [Rapier 管线][sable-rapier]
- **交互与同步。** 实体与子世界的碰撞有专用处理代码。服务端按玩家管理追踪，首次发送子世界标识、姿态、边界和区块数据，之后独立发送边界及批量运动快照，并为客户端插值提供时间信息。源码有 UDP 快照和普通连接的发送分支。Sable 作者明确提示其 Mixin 覆盖广，兼容成本需要按组合测量。 [实体碰撞][sable-collision] · [子世界追踪][sable-track] · [Sable 项目说明][sable-project]

### Create Contraptions 将方块保存为实体携带的局部结构

- **结构快照和行为。** 装配时以局部 `BlockPos` 为键捕获 `BlockState` 与可保留的方块实体 NBT，移除原位方块，拆解时按结构变换放回。移动逻辑走注册的 `MovementBehaviour`，点击走 `MovingInteractionBehaviour`。因此，能渲染原方块、能把 NBT 放回去、能在运动中执行原机器逻辑，是三项独立能力。 [Contraption][create-contraption] · [实体行为和坐标][create-entity] · [交互行为 API][create-behaviour]
- **运动和碰撞。** 轴承、平移机构等决定实体的位姿，体积有局部到世界的变换。碰撞器先筛世界 AABB 中的实体，再用局部碰撞形状和连续 OBB 检测接触，也为特定平移机构检查世界方块阻挡。这条路线适合由轨道、轴和执行器规定的运动。 [受控实体][create-control] · [碰撞器][create-collision]
- **容器和同步。** `MountedStorageManager` 按注册类型接管物品和流体容器，定向便携储存接口对上后发起转运。客户端首次追踪靠实体生成时的结构数据，额外的挂载容器状态有专门同步。上游对结构生成包有大小限制。交互包传实体 ID、局部方块坐标、面和手，由服务端核查目标与距离再执行行为。 [挂载容器][create-storage] · [便携储存接口][create-psi] · [实体生成数据][create-entity] · [生成包限额][create-limit] · [服务端交互包][create-packet]

## GTCEu、物流与多人

| 关注点 | 已有证据 | Astra 应验证的边界 |
| --- | --- | --- |
| GT 方块实体和多方块 | VS 官方兼容表将 VS 2.4.11 + GTCEu Modern 7.5.3 列为 Stable、置信度 Medium，并记录机器显示的视觉问题。该表未覆盖具体控制器和舱口的迁移步骤。对 Sable 未找到可复现的对应组合结果。Create 的通用源码提供快照及注册适配点。 [VS 兼容表][vs-compat] · [Create 挂载容器][create-storage] | 按车上独立库存、单机、GT 多方块、跨坐标系管网逐项验证。检查控制器重新成型、舱口引用、配方进度、侧面和盖板、EU 电压与电流、缓存能力句柄、区块卸载及重启。 |
| 货物唯一所有权 | NeoForge 的现有货运联测检查了物品组件、流体数量、端口旧句柄失效、断电留货和重复签收。真实 AE2 网络及完整多人客户端操作仍待验证。 [Astra 货运联测](../audit/1.21/17-logistics.md) | 以已有货运请求、运单和签收为边界。转运时由服务端根据稳定结构 ID、泊位和订单状态确定归属。重复确认应只返回已有结果。解绑即时失效，部分转运后的余货仍有确定归属。 |
| 乘员与权限 | Create、VS、Sable 都有专门的局部坐标处理，原版服务端看到的坐标与屏幕上目标可能不同。 [Create 交互包][create-packet] · [VS 射线][vs-ray] · [Sable 实体碰撞][sable-collision] | 服务端用当前或有限回溯的权威姿态重算射线、距离、遮挡和权限。对点击提供局部格和面，对站立者用接触点的位姿差带行，离开时传递相应速度。测试两人相向走、边缘跳落、接触切换、晚加入、重连和跨追踪边界。 |
| 管网与对接 | Create PSI 给出显式对接的例子。VS 对 Create 的距离、工具、机械与物流有专用兼容实现，说明真实区块也需要坐标适配。 [Create PSI][create-psi] · [VS Create 适配源码][vs-create] | 首版只在停稳和对齐后开放地面端口。以锁定状态、停泊朝向和具体端口面对接。封装物品、流体、EU 的模拟与实际提交，运动开始、端口拆除或卸载时撤销能力。 |

## Astra 的落地顺序

现有飞行由 Forge `RocketEntity` / `HvRocketEntity` 和 NeoForge `FlightRocket` 推进，已有轨迹、承运、乘员和交接逻辑。NeoForge `CabinPlatform` 将舱段放到世界格点，空间电梯已有独立轿厢实体与地面、轨道航线。船坞及回收坞则是 GT 多方块设施。这些边界适合把可动结构用在最后一段搬运，飞行、跨维移交与货运由现有入口继续负责。 [Forge RocketEntity][ia-rocket] · [Forge HvRocketEntity][ia-hv] · [NeoForge FlightRocket][ia-flight] · [CabinPlatform][ia-cabin] · [电梯轿厢][ia-elevator] · [轨道船坞][ia-yard] · [回收坞][ia-dock]

1. **固定路线转运台。** 先用一套小型预定义结构，支持同维度单轴平移、固定朝向、碰到乘员或阻挡时可停机。持久化服务器生成的结构 ID、当前和前一位姿、路线状态及结构版本。渲染使用局部方块模型批次，按若干合并的碰撞盒做筛选与接触检测，服务端决定搁停。乘员用同一位姿差带行，客户端插值用于视觉平滑。首轮验收包括两客户端同时站立、停机不夹人、追踪区块边界与重启复位。
2. **可装卸舱段与对接。** 先开放白名单舱壳、固定座椅、提示灯和 Astra 设计的货舱或接口。装配记录局部方块状态及受支持的方块实体状态。入轨和跨维继续测试原任务交接。到站后开放已有 GT 货运端口，交互用结构 ID、局部格点和朝向，物料继续由现有运单规则签收。验收加入两人同时使用接口、目标被占用、满仓、断电、取消、重试和载货重启。
3. **受控装配与回放。** 加入有界的连续结构扫描和搭建权限检查，按目标体积、世界边界、区块状态、可替换性及朝向预检。服务端日志记录操作 ID、结构所有权和提交阶段。源、快照、目标间只允许一处拥有可访问的库存，写入中途失败或存档重载时按阶段恢复。保留工单的幂等确认。关闭任意角度回放，要求格点和已支持的直角旋转。先验收多区块装配、旋转后方块方向、各提交点中断恢复与物料守恒。
4. **需要时另开刚体原型。** 只有可自由航行、接触约束或移动中施工成为玩法要求时，才扩大到子世界。Forge 试 VS，NeoForge 试 Sable 的公开 API。以两个后端各跑一次相同的地形碰撞、站立、方块交互、重启和一组 GT 对接验收。保存 Astra 的业务 ID、货单和结构描述，外部后端 ID 只由适配层持有。换版本时按 Astra 原有独立存档策略测试。

### 性能与风险验收

- **移动中的成本。** 结构块数、外轮廓接触面、活跃方块实体数、相邻区块和玩家观察者数量都应独立变化。原型先用约 256 和 1,024 块两档，分别测 1 和 4 个活动平台、2 和 8 个客户端，逐个打开方块实体、交互与光影。记录相同场景禁用平台时的基线，对比服务端平均和 P95 刻耗时、装配与卸载尖峰、首次追踪字节数、每秒每玩家同步量、客户端帧时间与内存。档位用于构造负载，容量上限由实测定。
- **快照大小与状态收敛。** 初次追踪发送结构版本和分片快照，正常运动只送姿态和停机标记。方块状态、货物状态随各自修订更新。使用结构版本检验交互，丢包、乱序或旧版缓存触发重取快照。大量结构的带宽瓶颈应先与原版区块流量区分开。
- **碰撞与乘员风险。** 固定路线平移先使用扫掠碰撞，记录循环中最早可推进距离。旋转和高速运动需追加窄相与穿透复测。移动中实体可能被夹在静止世界与结构之间，验收场景包括门口、台阶、低顶、移动边缘、落下实体、两平台接近及玩家加入时正在接触。保留可恢复的停机位置。
- **保存、卸载和网络互操作。** 测装配一半后异常退出、世界保存时撤销能力、目标卸载、服务端重启后重复提交、报废和跨维失败。GT 的方块实体 NBT 可反序列化只证明数据读取成功，仍须测成型、运行以及功耗与物料守恒。把 Create、GTCEu、GCYR 和渲染组合固定到可重现的版本再扩大范围。

[vs-version]: https://modrinth.com/mod/valkyrien-skies/version/pOkdwuUh
[vs-project]: https://modrinth.com/mod/valkyrien-skies
[vs-releases]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/releases/tag/release%2F2.4.11
[vs-wiki]: https://valkyrienskies.org/wiki/Valkyrien_Skies
[vs-compat]: https://valkyrienskies.org/wiki/Compatibility_list
[create-forge]: https://modrinth.com/mod/create/version/8amzvn9x
[create-neo]: https://modrinth.com/mod/create/version/UjX6dr61
[aero-version]: https://modrinth.com/mod/create-aeronautics/version/demX2roU
[aero-project]: https://modrinth.com/mod/create-aeronautics
[sable-version]: https://modrinth.com/mod/sable/version/fg9dTRz9
[sable-wiki]: https://github.com/ryanhcode/sable/blob/main/wiki/Home.md
[vs-license]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/LICENSE
[vs-versions]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/gradle.properties#L21-L62
[vs-build]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/forge/build.gradle#L158-L208
[vs-assembly]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/kotlin/org/valkyrienskies/mod/common/assembly/ShipAssembler.kt#L103-L261
[vs-transform]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/kotlin/org/valkyrienskies/mod/common/VSGameUtils.kt
[vs-terrain]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/java/org/valkyrienskies/mod/mixin/server/world/MixinServerLevel.java#L176-L291
[vs-ray]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/java/org/valkyrienskies/mod/mixin/feature/clip_replace/MixinLevel.java
[vs-entity]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/java/org/valkyrienskies/mod/mixin/feature/entity_collision/MixinEntity.java
[vs-drag]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/kotlin/org/valkyrienskies/mod/common/util/EntityDragger.kt
[vs-save]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/kotlin/org/valkyrienskies/mod/common/ShipSavedData.kt
[vs-track]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/java/org/valkyrienskies/mod/mixin/server/world/MixinChunkMap.java#L76-L113
[vs-create]: https://github.com/ValkyrienSkies/Valkyrien-Skies-2/tree/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/java/org/valkyrienskies/mod/mixin/mod_compat/create
[create-license]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/LICENSE.md
[create-contraption]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/Contraption.java
[create-entity]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/AbstractContraptionEntity.java
[create-control]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/ControlledContraptionEntity.java
[create-collision]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/ContraptionCollider.java
[create-behaviour]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/api/behaviour/interaction/MovingInteractionBehaviour.java
[create-storage]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/MountedStorageManager.java
[create-psi]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/actors/psi/PortableStorageInterfaceMovement.java
[create-limit]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/data/ContraptionSyncLimiting.java
[create-packet]: https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/sync/ContraptionInteractionPacket.java#L20-L55
[aero-build]: https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/1080f2a98658bd4444586c5b8fd2d7776eadb4ab/gradle.properties#L30-L44
[aero-deps]: https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/1080f2a98658bd4444586c5b8fd2d7776eadb4ab/simulated/neoforge/src/main/resources/META-INF/neoforge.mods.toml#L31-L48
[aero-license]: https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/1080f2a98658bd4444586c5b8fd2d7776eadb4ab/LICENSE.md
[aero-assembler]: https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/1080f2a98658bd4444586c5b8fd2d7776eadb4ab/simulated/common/src/main/java/dev/simulated_team/simulated/content/blocks/physics_assembler/PhysicsAssemblerBlockEntity.java
[aero-assembly]: https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/1080f2a98658bd4444586c5b8fd2d7776eadb4ab/simulated/common/src/main/java/dev/simulated_team/simulated/util/SimAssemblyHelper.java
[aero-bearing]: https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/1080f2a98658bd4444586c5b8fd2d7776eadb4ab/simulated/common/src/main/java/dev/simulated_team/simulated/content/blocks/swivel_bearing/SwivelBearingBlockEntity.java
[sable-license]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/LICENSE.md
[sable-project]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/README.md
[sable-assembly]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/common/src/main/java/dev/ryanhcode/sable/api/SubLevelAssemblyHelper.java
[sable-plot]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/common/src/main/java/dev/ryanhcode/sable/sublevel/plot/ServerLevelPlot.java#L335-L421
[sable-physics]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/common/src/main/java/dev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem.java#L218-L302
[sable-rapier]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/sable_rapier/src/main/java/dev/ryanhcode/sable/physics/impl/rapier/RapierPhysicsPipeline.java
[sable-collision]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/common/src/main/java/dev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision.java
[sable-track]: https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/common/src/main/java/dev/ryanhcode/sable/sublevel/system/SubLevelTrackingSystem.java
[ia-rocket]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/rocket/RocketEntity.java
[ia-hv]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvRocketEntity.java
[ia-flight]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/hv/FlightRocket.java
[ia-cabin]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/station/CabinPlatform.java
[ia-elevator]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/elevator/ElevatorCabinEntity.java
[ia-yard]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/shipyard/OrbitalShipyardMachine.java
[ia-dock]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/freight/ReturnDockMachine.java
[create-license-forge]: https://github.com/Creators-of-Create/Create/blob/mc1.20.1-6.0.8/LICENSE.md
[aero-propeller]: https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/1080f2a98658bd4444586c5b8fd2d7776eadb4ab/aeronautics/common/src/main/java/dev/eriksonn/aeronautics/content/blocks/propeller/bearing/propeller_bearing/PropellerBearingBlockEntity.java
