# 可选行星后端、Mixin 接管与底层解耦

日期：2026-12-08。状态：架构决策与执行规范。D0 已提交 `db761cd`，含 GCYR 的完整地球任务、reload、非法 ACK 拒绝、关闭接管和恢复默认后的保存重进验证通过，见 [23 号记录](archive/23-d0-provider-implementation.md)。配套玩法、源码审计、工业产线和 D0-D9 路线见 [21 号计划](archive/21-orbital-industry-roadmap.md)。

内容和近期顺序补充见 [24 号计划](24-space-program-and-industry.md)，天体/所有轨道客户端接管见 [25 号方案](25-celestial-simulation-and-rendering.md)。近期先完成太阳/日照权威数据与小型原型进度；GCYR 仍是当前运行目标，GTOCore 仍只作吸收来源。

> 本文记录 2026-12-08 的架构讨论。Ad Astra 后端及双装融合已取消。下文中涉及它们的阶段编号、接口与试验组合仅供查阅。现行环境见[双版本移植记录](audit/1.21/README.md)。

## 1. 当时的方向

Immersive Astra 保留自己的航天器、地面设施、实物空间站、任务、物理、网络与渲染，同时作为 GCYR/Ad Astra/工业扩展之间的胶水层。后端内容通过大量、分组、可选择的 Mixin 适配到我们的真实航天流程。减少对 GCYR 源码的改动，不维护一个改写所有功能的 GCYR 分叉。

GTOCore 的空间站、太阳能、研究和工业内容作为源码与资源吸收来源，移植、复制或改造后归入我方对应模块；实际采用时保留来源、版权声明与适用许可证，记录改动。其源码审计与吸收清单见 21 号计划 7.3。

这是明确接受的维护路线：不同版本会带来目标签名、注入顺序和其他 Mixin 冲突，需要固定兼容版本、逐组验证并持续维护。当时的首要目标是解开核心对单一后端的依赖。

产品模式：

| 安装情况 | 预期行为 | 当前证据 |
| --- | --- | --- |
| 无 GCYR、无 Ad Astra | Mod 可启动；原创资源/设施可注册，保留 builtin 调试路线，现阶段正式玩法有限 | 既有无 GT/GCYR 专服启动记录；完整无后端客户端仍待验 |
| 仅 GCYR | GCYR 供应行星和内容，选定功能接入我方任务、站点与航天器 | 当前地球轨道往返记录通过；完整行星系统待做 |
| 仅 Ad Astra | Ad Astra 供应行星和内容，使用同一套我方航天服务 | 已取消 |
| GCYR + Ad Astra | 共有星球由 Ad Astra 提供主要世界；差异内容保留；GCYR 独有资源/生成合入选定星球 | 已取消 |

“我方可选依赖”不会取消其他 Mod 自己的强制依赖。GCYR 仍需其 GT/库依赖；Ad Astra 也需其正常依赖。无后端启动不承诺可以从有这些方块的旧存档中随意卸载后端而不丢数据。

## 2. 当前需要解开的依赖

以下是 D0 前的源码审计快照与迁移目标。已落地的目录、解析器、服务端快照/客户端 ACK、世界固定、功能委托与 GT 装填端口见 [23 号实现](archive/23-d0-provider-implementation.md)；本文件中的完整任务、站点、研究与多后端契约仍含未来设计。

路径相对 `forge/src/main/`。

| 当前入口 | 耦合 | 迁移目标 |
| --- | --- | --- |
| `java/.../dimension/PlanetRegistry.java:4,15,22,30` | 注册门面直接调用 `GcyrPlanets` | 仅访问 `BodyCatalog`、`RouteResolver` 与 provider 注册表 |
| `java/.../rocket/RocketEntity.java:33,233,236` | 船体扫描 GCYR 芯片并决定目的地 | 通过 `DestinationResolver` 读入中立目标，由 `MissionAuthority` 决定可否飞行 |
| `java/.../launch/gt/LaunchComplexMachine.java:10,285` | GT 发射场直接读取 GCYR 目标 | `GroundService` 只接收中立任务计划，物品解释由适配器负责 |
| `java/.../client/render/EarthOrbitVisuals.java:6,34` | 视觉知道 GCYR 轨道 ID 和到达高度 | 按服务端 `DimensionBinding` 和 `VisualProfile` 识别地球，不依赖后端类 |
| `java/.../rocket/OrbitalNavigation.java:20` | 半径/MU/安全轨道固定为地球 | 导航状态持有 BodyId 和物理参数快照 |
| `resources/immersiveastra.gcyr.mixins.json` | 已有旧火箭、舱内环境、地球天空接管 | 扩展为有依赖、可诊断的功能组，避免“装了就全部覆盖” |
| `java/.../IA.java:73` 与 `launch/gt/*` | 已按 `gtceu` 存在注册，但只适配 stock GTM | 保持可选注册；新增独立 GT 端口和版本/profile 选择 |

现有 `GcyrBridge` 和 Mixin plugin 已提供装载门禁，本轮没有证据说明这些直接调用已导致无后端崩溃。改造的原因是单后端业务耦合和未来组合扩展，不能把可选声明当成已经彻底解耦。

## 3. 分层与代码归属

首轮保持一个发行 jar，按包和构建检查隔离。仅在实际依赖冲突需要时拆 Gradle 子模块，不先引入额外发布体系。

```text
cn.minerealms.ImmersiveAstra
  core/
    body/          BodyId, BodyDefinition, BodyCatalog, DimensionBinding
    feature/       FeatureCatalog, EffectiveProfile, CompatibilityReport
    mission/       MissionPlan, MissionLeg, MissionAuthority, MissionJournal
    station/       StationId, StationRegistry, StationServices, RoomGraph
    resource/      VesselResourceLedger, PropellantSpec, EngineSpec
    research/      TeamResearchSavedData, ResearchRequirement
  platform/forge/  注册、SavedData、区块票据、事件与网络接线
  flight/          现有预载、Ready 握手、坐标交接与载具转移
  rocket/          原创载具、分级、乘员与舱内活动
  launch/          原创地面设施和中立服务接口
  client/          相机、仪表、地表/大气、光影桥
  compat/
    builtin/      独立测试路线
    gcyr/         行星/物品/环境/站点适配及 mixin
    adastra/      未来同类适配及 mixin
    gt/stock/     GTM 7.5.3 机器、配方、能源与流体端口
    gtnn/         可选化学、材料和研究配方
    gtca/         可选轨道工业和电梯
```

包路径是目标归属，不要求一次重命名所有已有类；先改调用方向再按小提交迁移。`immersiveastra:*` 注册 ID、实体类型、现有 NBT 和网络版本不能因整理包而随意改变。

依赖方向：`compat -> core`，`platform/flight/rocket/client -> core`。核心任务/站点/物理签名不得引用 `argent_matter.gcyr`、`earth.terrarium.adastra`、`com.gregtechceu`、`com.gtolib` 等可选类型。原生 Forge/Minecraft 类型可在平台端口出现，不要求本轮改成完全脱离 Minecraft 的纯 Java 引擎。

## 4. 需要固定的核心契约

| 契约 | 关键内容 | 责任 |
| --- | --- | --- |
| `BodyId` | 我方稳定 ID，例如 `immersiveastra:earth`、`immersiveastra:moon` | 表达天体身份，区别于世界注册键 |
| `BodyDefinition` | 半径 m、MU、旋转、引力、环境剖面、光照/太阳能模型、来源和版本 | 提供物理与环境参数，不保留第三方 Planet 对象 |
| `DimensionBinding` | BodyId、地表/轨道维度、provider、坐标映射、交接高度、视觉 profile | 把游戏场景绑定到天体；读旧绑定时可保留旧维度 |
| `PlanetProvider` | 导入中立定义和维度绑定，报告能力与缺项 | 只有具体适配器读取第三方 API |
| `DestinationResolver` | 从芯片、任务物品/面板请求解析 BodyId、可选站点和来源 | 解析不代表授权；未知目标有明确错误 |
| `RouteResolver` | 生成某一 MissionLeg 的局部 `FlightRoute` | 复用当前跨界机制，不能决定全部任务许可 |
| `MissionAuthority` | 校验团队、站内位置、飞船、研究、燃料、电力、目标站/部署包 | 所有后端的出航和落地请求在服务器汇合 |
| `StationServices` | 实际站点的对接、环境、能源、库存与科研能力快照 | 决定能否服务某条任务，而非读客户端等级 |
| `EnvironmentBridge` | 房间/飞船/防护装备到氧气、温度、压力伤害的映射 | 选定一条权威计算路径，避免双重环境伤害 |
| `IndustrialPort` | 可模拟/执行的物品、流体和能源访问及能力描述 | 隔离 GTM 和未来 FE/其他能源实现 |
| `VisualProfile` | 天体贴图来源、天空/大气、地表参数、太阳/日食状态 | 渲染不再通过 GCYR 固定世界键识别地球 |

GCYR 的 earth/luna/mars JSON 中重力分别为 9.806、1.625、3.72076；半径和 MU 缺失，需要显式补足。温度、太阳能值和距离字段也必须按来源解释，不能把游戏中的 solar_power 倍数当 W/m²，或把所有 `distance_from_parent` 都当日心轨道距离。

Ad Astra 1.20.1 的 Planet 是另一套字段：dimension、oxygen、temperature、gravity、solarPower、solarSystem、可选 orbit、tier、additionalLaunchDimensions。本轮只核对了该记录；具体 API、网络和环境 Mixin 必须针对目标 jar 再审计。官方默认分支目前是 1.21.1，不以其 API 替代本项目版本。

### 4.1 数据与网络

采用三个不同对象：

1. **定义**：由 datapack 与 adapter 导入的天体、发动机、配方和 feature 描述，使用 Codec/JSON 解析与校验。
2. **存档状态**：实际选择的 provider、世界绑定、站点、任务、资源操作和团队进度；带 schema 版本。
3. **客户端快照**：服务器生成的只读任务/环境/视觉信息；不传第三方 Planet 实例或任意注册表全量对象。

profile 与定义快照有 session epoch、revision 和内容 hash。重连、服务器重启和 reload 必须允许重新同步；客户端未确认的新定义不用于出航。每条跨界沿用现有会话/序号检查，目标维度和边界由服务器签发，不让客户端自报任意 BodyId 就获得路由。

## 5. Feature 选择与双装规则

### 5.1 选择粒度

允许分别选择行星供应、旧火箭替换、氧气/温度适配、空间站适配、GT 科研、GTNN 化工、GTCA 工业与渲染接管。部分选择具有依赖：开启真实航天替换，必须同时有可用的任务、路线、环境和资源服务；不能只取消原火箭而不提供可用流程。

启动期按已安装 Mod、版本和字节码预检决定可装载的适配能力集合。已装载的行为注入在执行时查询当前服务器/世界的 EffectiveProfile；该世界未选择接管时透传原行为，客户端按服务器快照决定表现。这样同一客户端可以进入不同 profile 的服务器/世界，不需要热卸载 Mixin。

只有改变启动能力集合、类结构或注册内容才需要重启。实际选择的 profile 在世界中保存；行星绑定、生成规则、在途任务等敏感选择只在启动/载入时解析，后续改变走显式迁移。纯界面选项可独立更新，不宣称所有 feature 都能即时切换。物品/方块注册不随进入不同世界而反复增删。

以下为拟定配置语义，尚未实现，不是可以直接放入当前版本的配置：

```toml
[integration]
profile = "auto"
sharedPlanetProvider = "ad_astra"
uniqueContentPolicy = "preserve"
realisticFlight = true
requireStationForInterbody = true
gcyrResourceOverlay = true

[industry]
profile = "stock_gtm"
gtnnChemistry = true
gtcaOrbitalIndustry = true
```

`auto` 只对新世界生成建议：两者皆无用 builtin；仅一个则选它；双装共有天体以 Ad Astra 为主，独有天体保持其来源。解析后的结果持久化，已有世界不会因为刚安装第二个 Mod 就自动换掉其星球。

`stock_gtm` 使用本项目的 GTM 7.5.3 工业端口；GTNN/GTCA 选项需检查相应 Mod、依赖和兼容版本。显式要求却缺失的功能报告为不可用，不能悄悄变成免费任务。

当前 `mods.toml` 的可选 GT 版本范围仍是 `[7.5.3,8)`。D0 固定并检查实际 GTM 7.5.3 API 与装载门禁。吸收 GTOCore 代码时将专用 GT/gtolib 调用迁到本项目端口，按实际采用内容处理依赖，不新增 GTOCore/Odyssey 适配器或发行变体。

### 5.2 共有内容与差异内容

| 内容 | 双装新世界规则 |
| --- | --- |
| 地球、月球、火星等共有天体 | 手工维护 BodyId 映射，Ad Astra 为地表/轨道主要 provider；不按显示名自动合并 |
| GCYR 独有天体/资源 | 保留来源与注册 ID，建立自己的绑定；进入我方任务规划 |
| GCYR 独有矿物、材料、群系特征 | 通过可选数据/生成适配加入对应 Ad Astra 星球，逐条定义地层、权重和配方用途 |
| 重复的矿物/基础材料 | 选择配方/tag 统一策略，避免两套同义矿额外翻倍产出；不强制替换所有已有方块 |
| 原有行星选择器和目的地芯片 | 作为中立任务目标输入；共有天体只展示一个主要目的地，旧键仍可解析 |
| 环境、重力、太空服 | 每个场景选定权威来源，再叠加我方舱压/资源；不同时执行两套伤害和重力 |
| 地球轨道视觉 | 保持单一地球 VisualProfile，映射不同后端轨道；其他星球采用各自定义 |

GCYR 与 Ad Astra 的重复维度注册可以保留，用绑定和入口控制避免新玩家走入重复内容；删除注册会影响已有存档和第三方引用，不作为第一步。旧 GCYR 站点在旧维度可继续被我方站点系统识别，迁移与否由明确的世界迁移步骤决定。

## 6. 大规模 Mixin 的分工与维护

### 6.1 功能组

| 功能组 | 要修改的行为 | 必须接入的我方服务 |
| --- | --- | --- |
| GCYR 旧火箭/扫描替换 | 现有 `RocketScannerMachine.setRocketBuilt`、`RocketEntity.startRocket/goToDestination`；按选择启用 | 船体制造/任务入口与 MissionAuthority |
| GCYR 行星/站点请求 | 芯片目标、站点创建/打包部署、其他直达路径 | DestinationResolver、部署事务、站点注册与许可 |
| GCYR 环境 | 已有舱内 Oxygen/Temperature 保护，扩展真实站房间和装备 | EnvironmentBridge |
| GCYR 天空 | 已有地球轨道 sky/effects 接管，替换为中立 VisualProfile | 渲染与连续高度快照 |
| Ad Astra 航行 | 未来审计旧火箭发射、行星选择、落地/建站服务端包和资源逻辑 | 同一个 MissionAuthority，不能只拦客户端按钮 |
| Ad Astra 环境/天空 | 未来核对氧气、温度、重力、轨道天空、装备 | EnvironmentBridge、VisualProfile |
| 双装冲突协调 | 重复行星入口、双重环境/重力、重复配方或生成、旧火箭旁路 | EffectiveProfile、BodyCatalog、配方/生成覆盖 |
| GT 研究与工业约束 | 必要的机器完成事件、科研数据、站点环境条件 | TeamResearch、StationServices、IndustrialPort |

Mixin 负责拦截、映射、委托与结果回填，任务状态和资源逻辑放在核心服务。新增配方、材料绑定和 datapack 内容使用正常注册入口；需要修改上游行为时使用 Mixin。这样可以保留大规模适配能力，同时让主要业务可独立审计。

### 6.2 每个注入必须登记

每个功能组维护 manifest：feature ID、后端及版本范围、目标类、方法 descriptor、注入位置、服务端/客户端归属、前置功能、冲突对象、失败行为和运行用例。

具体要求：

1. optional plugin 按早期加载列表、版本和启动能力集合决定是否应用；检测不得提前加载缺失后端类。注解目标、Accessor、插件及共享帮助类也不能把可选类型泄漏到通用装载路径。运行中的行为注入查询当前世界/服务器 profile，未选择接管时透传。
2. 后端不存在时跳过其全部 Mixin。在变换前按版本清单与原始字节码预检整个功能组，签名不匹配就不应用该组并输出兼容报告；缺少必需组时禁用我方对应航行功能。不能只取消原火箭而漏掉替代入口，也不能形成两套同时工作的飞行控制器。基础无后端启动必须通过；未知的字节码变换冲突仍可能中止启动，不能承诺捕获一切 Mixin 错误后继续运行。
3. 只对已验证版本声明支持。未知版本按功能降级或拒绝开启受影响组，不用笼统 `required:false` 掩盖零注入。
4. 默认使用精确 Inject/Redirect/WrapOperation 等最小必要注入，记录互斥和优先级。确需覆盖方法时有逐版本测试；不把大量全局 `@Overwrite` 当唯一方案。
5. 第三方服务端包必须检查玩家、世界、距离、成员权限、当前任务、资源和请求频率。客户端 UI 的禁用仅是表现。
6. 一个物理量只由一个控制器写入：飞船位姿、乘坐关系、重力、氧气伤害、温度伤害和资源扣除分别指定责任方。
7. 能力健康检查必须覆盖注入是否实际命中。配置选择、后端版本、禁用原因和绑定关系能从诊断命令查询。

初始化分阶段处理：loader 期确定可用 Mixin 能力集合和安全类型门禁；Mod 注册期挂载兼容版本的适配器；服务器数据加载后解析该世界的实际行星与 profile；世界可用后检查路线/站点；玩家握手后同步权威选择，断开连接时清理客户端 profile。避免在 loader 期缓存一次“未找到”后永远不重新解析，也避免在世界未加载时访问 PlanetData。

## 7. 航行架构：从维度对到多段任务

现有 `FlightRoute` 继续描述一次边界交接。新增 `MissionPlan` 负责完整目标，不再让“目标维度存在”直接意味着可以从地面飞到任何星球。

```text
SURFACE_ASCENT -> LOCAL_ORBIT -> STATION_RENDEZVOUS
-> DEPARTURE_SERVICE -> TRANSFER_INJECTION -> CRUISE
-> CAPTURE -> DESTINATION_STATION -> DESCENT
-> SURFACE_OPERATIONS -> ASCENT_RENDEZVOUS -> RETURN_SERVICE
```

出发、到达、着陆、回程可以使用不同载具或组合件，分别记录实体 UUID、任务 UUID 和端口。计划保存 BodyId、起止站点、机动、资源预算、状态和恢复标记。既有 `FlightTransferCoordinator` 的单次实体交接不承担团队研究和整段星际资源预算。

跨天体放行在站内审批、离港、注入点火前重复核对关键条件。离港后站体拆除不会把已经飞出的船瞬移回站；按已持久化任务、实际船载资源和替代目标处理。返航储备被占用时不能同时被另一个任务承诺。

物理空间、MC 世界位置与视觉高度继续分离：物理轨道用 Orekit 的天体中心状态；站与船在某个轨道维度中交会；天空按物理视角和时间绘制。场景压缩/跨界本身不凭空改变轨道能量或任务质量。

长航首版使用可保存的简化转移、限定时间压缩和事件节点，不在玩家离线时实时积分整个太阳系。保存的航行时钟、资源结算与停服规则一致，不能通过反复重连跳过机动或复制船只。多人船员共享同一任务时钟。

新增可航行方块站是独立于 `FlightRoute` 的大对象迁移任务。航程中不改变局部方块坐标，捕获后按预留、冻结、目标暂存、所有权提交、清理源、转移乘员和重建多方块的日志流程进入目标 provider 轨道。D0 的单载具 ACK 不能直接视为整站库存迁移保证；具体约束见24号。支持的 GT/第三方机器必须登记序列化与冻结适配，不支持者保留在固定站而阻止整站启航。

## 8. 地表生成融合与存档兼容

### 8.1 生成内容移植

GCYR 的独特材料和地表生成向 Ad Astra 迁移是明确的远期交付项。先清单化每个矿物、地层、群系特征、结构和配方依赖；再决定通过 biome modifier、configured/placed feature、datapack 覆盖或生成器 Mixin 实现。不能只把一张纹理换过去就算迁移。

默认只对新生成区块应用新生成规则，已生成区块保持原样。确需补矿时提供显式迁移任务、区块范围、版本标记和恢复记录；不在普通启动/reload 时全世界重新生成。群系基础岩石、矿石替换目标与分布高度要匹配 Ad Astra 的实际定义。

同一矿物的来源与产量记入兼容表，保留独有物品/流体注册 ID 和机器用途。缺少相关 Mod 时跳过其 overlay，不注册悬空引用；配方加载在所有相关材料注册完成后执行。

### 8.2 旧世界策略

1. 新世界确定并保存 EffectiveProfile、BodyId 映射和版本；安装第二后端只增加候选能力。
2. 旧 `gcyr:*`、`ad_astra:*` 和 `immersiveastra:space` 世界键继续存在；不通过重命名目录实现合并。
3. 旧芯片键如 `gcyr:current_planet` 继续解析，转换成中立请求；验证实际目的地与权限后才使用。
4. 旧站点坐标/整数 ID 绑定到新 Station UUID；先发现、导入、检查重复与库存，再开放服务。登记已有站不凭空补上能源和气密。
5. 旧 Rocket NBT 的原始键保留，新增 schema。旧任务没有足够物理/资源信息时使用明确的 legacy 恢复模式，不能在重登时突然按新预算毁船或补满资源。
6. 切换主要 provider 需要迁移报告：玩家、站点、船只、库存、任务、传送点和第三方引用。迁移前有可恢复备份，处理后有 ID/坐标核对和失败恢复。
7. 不自动删除旧维度/区块；迁移完成也保留别名读取。卸载提供材料方块的 Mod 属于另一类存档操作，需单独说明。

## 9. D0 实施拆分

每步可独立审查，避免同时改网络、坐标和存档造成回归难以定位。

| 任务 | 具体修改 | 验收 |
| --- | --- | --- |
| A0 基线固定 | 固定 7.5.3/GCYR jar、当前签名和 Mixin 命中清单；保存已有路线输出 | build 与基线记录一致，当前维度/高度/资源不变 |
| A1 中立数据 | BodyId/BodyDefinition/DimensionBinding/Provider；builtin + GCYR 导入 | earth/luna/mars 正确解析；错误参数和缺数据有受控错误 |
| A2 路由门面 | PlanetRegistry 委托 catalog/resolver；芯片迁入 DestinationResolver | 当前路由与旧键读取保持；无 GCYR 不装载其适配类型 |
| A3 消费方迁移 | RocketEntity、LaunchComplexMachine、EarthOrbitVisuals 改用中立请求/快照 | 业务类不直接引用 GCYR；地球天空和 Y8000/轨道 Y600 映射保持 |
| A4 工业端口 | 隔离 GT 装填能力与注册入口，继续采用实际 7.5.3 API | 缺 GT 可启动；GT 发射场真实装填不变 |
| A5 profile/Mixin 诊断 | 启动能力集合、运行时 profile 委托、功能依赖、注入健康、世界 profile 保存、客户端同步/清理 | 未选择组透传原行为；不兼容功能有明确状态；缺/坏 adapter 不产生可绕过的半接管 |
| A6 运行与合入 | 本轮按用户要求仅测含 GCYR 的客户端/集成服务器；地球发射返回、reload、非法 ACK、关闭接管 | 地球完整往返、已列生命周期检查、默认配置重启和存档保持通过；未测无 GCYR 与独立专服 |

D0 不改默认航线物理参数，不引入新的生存站点 gate，不把多个后端迁移全部塞入一个提交。之后按 21 号 D1-D9 接入新玩法；站点 gate 在正常跨天体任务发布前完成。

## 10. 后续兼容矩阵与停止条件

| 环境 | 核心验收 |
| --- | --- |
| Forge + 我方，无 GT/GCYR/Ad Astra | 客户端/专服启动、存盘、原创注册和 builtin 调试；无可选类链接错误 |
| stock GTM + GCYR | 当前基线任务、原火箭接管、环境、GT 接口、月球与站点完整任务 |
| Ad Astra，无 GCYR | 同样的我方任务和站点规则，Planet/环境/原火箭入口无 GCYR 引用 |
| GCYR + Ad Astra + stock GTM | 共有星球唯一主要绑定，独有内容保留，环境/重力单写，旧芯片和站点可处理 |
| stock GTM + GTNN/GTCA 各种缺省组合 | 仅加载存在的材料/配方，科研和燃料可实际取得，无双倍产出和旁路 |

GCYR/Ad Astra/profile 未启用的场景也要回归：不因安装我方 Mod 就破坏未选择接管的内容。未适配版本不能默认标绿。关键 Mixin 未命中、资源不能守恒、同一实体有双控制器或旧世界绑定不明确时，停止开放该特性，先完成诊断和恢复。

目前支持范围以 18-20 号历史记录及 [23 号 D0 验收](archive/23-d0-provider-implementation.md) 为准；本文件不宣称 Ad Astra、双装世界、GTNN/GTCA 工业闭环或新空间站已经可用。GTOCore 吸收内容按我方对应玩法验收。本轮仅执行含 GCYR 的运行验证，无 GCYR 和其余矩阵是后续验证范围。

## 11. 核对入口

- 当前实现：[GCYR 历史接入与状态](archive/18-gcyr-integration.md)、[发射场](archive/19-launch-complex.md)、[最近实测](archive/20-launch-refinement.md)。
- 玩法、源代码基线与工业细目：[轨道工业计划](archive/21-orbital-industry-roadmap.md)。
- Ad Astra 1.20.1 分支：[固定源码版本](https://github.com/terrarium-earth/Ad-Astra/tree/5a986665e1d91e31c50321ff225a3fb23558ff35)，[Planet 记录](https://github.com/terrarium-earth/Ad-Astra/blob/5a986665e1d91e31c50321ff225a3fb23558ff35/common/src/main/java/earth/terrarium/adastra/api/planets/Planet.java)，[版本声明](https://github.com/terrarium-earth/Ad-Astra/blob/5a986665e1d91e31c50321ff225a3fb23558ff35/gradle.properties)。

对 Ad Astra 的完整方法签名与 Mixin manifest 在 D8 实施前补齐；本轮不依据 1.21.1 文档猜写 1.20.1 的注入点。
