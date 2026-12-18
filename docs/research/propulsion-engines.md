# IA 轨道与深空推进调研

范围为 Forge 1.20.1 和 NeoForge 1.21.1 的当前工作树。代码结论来自静态核对，运行状态以对应的仓库验收记录为准。新发动机、档位和航路均为游戏设计提案。所有新核能部件以封装物品和任务预算表达，热量、输出和维护用游戏刻、EU、舱数或档位计量。

## 现实技术和成熟度

| 现实推进方式 | 工作方式和实际成熟度 | 可借用的玩法 |
| --- | --- | --- |
| 固体、液体及混合化学推进 | 燃烧产物带走动量。液体可用于主级和转移级，固体适合起飞助推。NASA SLS 的 RS-25 液体主机及固体助推器已有实际飞行经历。混合型也有飞行示例，具体设备成熟度不同。 [NASA SLS](https://www.nasa.gov/reference/space-launch-system/) · [NASA 小型航天器推进 §4.6.1](https://www.nasa.gov/smallsat-institute/sst-soa/in-space_propulsion/) | 大推力起飞、短时入轨和着陆仍是化学级的主场，返回舱继续翻修。 |
| 冷气、单组元和双组元姿控 | 冷气储压后喷出，结构直接、机动预算低。化学单组元和双组元也长期用于航天器轨控和姿控。 [NASA 小型航天器推进 §4.6.1](https://www.nasa.gov/smallsat-institute/sst-soa/in-space_propulsion/) | 主驱动与靠泊、着陆、救援分工。小推力姿控配独立储备。 |
| 电推进，包括霍尔、栅格离子、电喷雾和电热 | 电源供给推进器，推进器消耗工质。霍尔和栅格离子已有深空任务飞行经验，分别可看 SMART-1 和 BepiColombo。典型取舍是低推力、长时间工作与高工质效率。 [ESA SMART-1](https://www.esa.int/Science_Exploration/Space_Science/SMART-12) · [ESA BepiColombo 巡航记录](https://www.esa.int/articles/about-us/directorates/operations/end-of-the-blue-glow-bepicolombo-turns-off-solar-electric-propulsion-for-mercury-arrival) · [NASA §4.6.2](https://www.nasa.gov/smallsat-institute/sst-soa/in-space_propulsion/) | 氩、氙、氪保留为轻载或节省补给的支线。电力和工质各自结算。 |
| 太阳帆及其他借用外界动量的系统 | 光帆靠光压，JAXA IKAROS 已实测光子加速。系绳等也有在轨演示，能力依赖环境和任务。 [JAXA IKAROS 飞行结果](https://www.jaxa.jp/press/2010/07/20100709_ikaros_e.html) · [NASA §4.6.3](https://www.nasa.gov/smallsat-institute/sst-soa/in-space_propulsion/) | 可启发轻型探测支线。本次五级发动机无需新增太阳帆。 |
| 裂变核热推进（NTP） | 裂变提供热量，独立工质受热后喷出。Rover/NERVA 完成过地面试验，尚无实际在轨推进任务。GAO 记录 DARPA 于 2025-04-02 结束 DRACO，早期计划中的演示年份已失效。 [NASA 太空核推进](https://www.nasa.gov/space-technology-mission-directorate/tdm/space-nuclear-propulsion/) · [GAO 2025 评估第 70 页](https://www.gao.gov/assets/gao-25-107591.pdf#page=70) | IV/LuV 采用封装能源盒与独立工质，轨道点火、短时机动、冷却后再次使用。 |
| 裂变核电推进（NEP） | 裂变供能后发电，再驱动电推进器。空间裂变供电已有历史，NASA 的 SR-1 Freedom 深空核电推进仍是计划中的验证任务。 [NASA 太空核推进](https://www.nasa.gov/space-technology-mission-directorate/tdm/space-nuclear-propulsion/) · [NASA SR-1 Freedom](https://www.nasa.gov/mission/space-reactor-1-freedom/) | 提供「发电容量与推进器能力分开」的设计参照。IV/LuV 两款本次采用核热推进。 |
| 热核聚变推进 | NASA NIAC 的 Direct Fusion Drive 是任务和推进概念研究。LLNL 的点火成果属于地面实验，离持续发电和飞行应用仍有工程距离。 [NASA TechPort 聚变冥王星任务研究](https://techport.nasa.gov/projects/93994) · [LLNL 从点火到聚变能源](https://str.llnl.gov/str-julyaugust-2025/ignition-energy) | ZPM/UV 将持续运行、冷却余量和高通量运输设为玩法能力。 |
| 曲率航行 | Alcubierre 度规等属于理论研究，目前没有经过实验验证的曲率推进器。IA 的 UHV 有效光速取自游戏航线的速度指标。 [Alcubierre 原论文](https://arxiv.org/abs/gr-qc/0009013) · [NASA NTRS 推进突破评估](https://ntrs.nasa.gov/citations/20060000022) | 航图锁定两端导航信标，在轨道外侧进入独立巡航状态，接近目标后切回常规机动。 |

神秘和星辉属于 IA 的幻想设定。GT 蒸汽、发电机的燃料热值、现实比冲和游戏航线速度分别用各自的口径。

## 仓库现状

### 地面发射与短程载具

| 路线 | 现有资源和执行入口 |
| --- | --- |
| P-01 / LP-0，L-10 / LP-1，C-20 / LP-2 | 两版的化学预算由共享的 `HvVehicle`、`HvPropulsion`、`HvFlightComputer` 驱动。主路径接收 GT RP-1 火箭燃料、煤油或轻燃油，另加液氧和 EU。Forge 主控 `HvGroundMachine.action` 装配、供料后发射 `HvRocketEntity`。NeoForge `LaunchComplexMachine` 配合 `FlightRecipes` 支持已加注套件及现场供料，驶入 `FlightRocket.start`。P-01 跑探空，L-10 跑无人两级轨道验证，C-20 承担载人、建站及常规货运，各有资格、净空和回收条件。 [共享飞控][hv-computer] · [Forge 主控][forge-ground] · [NeoForge 主控][neo-ground] · [NeoForge 配方][neo-recipes] · [首航](../27-hv-first-flight.md) |
| H-40 / LP-3 | IV 化学重型货箭。Forge 的 `HvGroundMachine.Kind.LP3` 和 NeoForge 的 `HvVehicle.H40` / `FlightRecipes.heavyRecipes` 接入地面装配及 `assembleFreight`。重型泊位、签收、地面回收和返舱翻修支撑大批装运。现有设计的 16 吨包络含货舱，常规 C-20 仍适合小批高频。 [H-40 与回收验收](../51-h40-lp3-design.md) · [Forge LP-3][forge-ground] · [NeoForge LP-3][neo-ground] |
| S-50 / Asterion | LuV 超重型发射，承担专项货运及重型电梯轨道端建材。Forge `launch.gt.LaunchComplexMachine` 将火箭燃料、液氧和 EU 充入 `rocket.RocketEntity`，随后触发倒计时。NeoForge `LaunchSystems` 的重型控制器从独立的 `heavy` 分支生成 `rocket.RocketEntity`，接受 GT 火箭燃料或 RP-1，再供液氧和 EU。该入口与 IV H-40 / LP-3 并存。 [Forge S-50 主控][forge-s50] · [NeoForge S-50 主控][neo-ground] · [重型电梯建设](../34-heavy-space-elevator-design.md) |
| EV/IV 神秘和星辉 | `HvPropulsion.supports` 将四个魔法方案限为 L-10。Forge `ArcaneContent` / `ArcaneRecipes` 注册，LP-1 选择 `assemble_thaumic_*` 或 `assemble_starlight_*`，装对应发动机与单组元混合液。NeoForge `PropulsionRecipes` / `FlightRecipes` 提供配方与各自已加注套件，`LaunchComplexMachine` 也检查对应引擎和混合液。GT、神秘时代及星辉魔法的实际配方依赖按路线分别检查。两种 IV 本人回收记录是亚尔夫海姆航标的独立进度。 [共享配置][hv-propulsion] · [Forge 可选联动][forge-magic] · [NeoForge 注册][neo-propulsion] · [Forge 专服联动记录](../37-pollution-and-arcane-propulsion-plan.md#13-首批实现2026-12-10) |

地面放行依旧由各发射台和对应实体完成。C-20-M/A、魔法 H-40/S-50 与魔法母站主驱动没有接线。Forge 的 `PollutionLegacyGcyrFuelMixin` 跳过 Pollution 两条面向旧 GT 配方表的 GCYR 油料配方，当前 GCYR 的 codec 油料桥尚未实现。Pollution/GTNN 注册的发电燃料也不会自动进入 IA 的装载白名单。 [旧配方拦截][gcyr-fuels] · [魔法推进实施](../37-pollution-and-arcane-propulsion-plan.md)

### 空间站、远征、短驳及长途货运

| 路线 | 运行时资源和执行入口 |
| --- | --- |
| S-0 地月转移与月面着陆器 | Forge `StationService.consumeBurn` / `deployLander`；NeoForge `StationOrbit` 与 `LunarSystems`。母站按站体质量、推进剂/液氧、能源和生命保障运行，站体资产留在固定站区。着陆器单独核验、部署并处理下降、上升和靠泊。 [Forge 母站][forge-station] · [NeoForge 母站][neo-orbit] · [NeoForge 着陆器][neo-lunar] · [地月闭环](../29-player-stations-and-static-lunar-travel.md) |
| 轨道船坞实际造船 | 两版 `OrbitalShipyardMachine` 按框架、系统、补给扣实际输入，离坞净空和建造条件通过后调用 `OrbitalVessels.depart`。EV 氮基探测器进入遥测，IV 氩基穿梭艇给部分远征和 P1 客运使用，IV 化学着陆器进入月面流程，LuV 氙基长途货船进入货运选择。船坞的工质和氧是造船阶段输入。 [Forge 船坞][forge-yard] · [NeoForge 船坞][neo-yard] · [船坞玩法](../orbital-shipyard.md) |
| F1 / H1 同天体货运与 P1 载人短驳 | `FreightData` 路由调用 `OrbitalFreight.payDeparture`，预留两端泊位并从站端消费燃料、液氧和 EU。F1/H1 是不同载荷/成本的既有货运班次。P1 用 `LiftPassengerShuttle`，通过 `/ia elevator shuttle` 订票。短驳的推进表现或 IV 穿梭艇的氩补给均未改写短驳任务账单。 [货运短驳](../42-freight-dispatch.md) · [P1 交接](orbital-handoff.md) · [Forge 航线][forge-freight] · [NeoForge 航线][neo-freight] |
| IV 氩、LuV 氙、ZPM 氦三、UV 氪单人远征 | 两版共享的 `Expeditions.Route` 把天体、等待刻数和工质舱绑定。航图仪与 `/ia expedition` 进入同一流程，校验起点、装备和落脚，抵达后结算已包含返程的舱数。比邻星 b 已可用 ZPM 氦三级前往，巴纳德 C 已有 UV 氪级入口。现有氦三是远征物品需求，尚无舰载热核引擎、舰船持续燃烧或整站曲率迁移。 [远征路由][expeditions] · [远征表及行星产业](../53-planet-expeditions.md) |
| LuV 行星际货船 | `FreightData` 绑定已服役 `FREIGHTER`；`InterplanetaryFreight.RoutePlan` 取两天体，`CelestialService.freightTransferTicks` 把星历距离压缩为航段时长，跨恒星系有固定时长分支。状态机处理装货、空船调位、出港、卸货、返航及退款。两版 `payDeparture` 均从母站扣通用化学燃料、液氧和 EU，船坞造船用的氙没有接进巡航扣账。 [Forge 账单及航段][forge-interplanetary] · [NeoForge 账单及航段][neo-interplanetary] · [星历时钟][freight-clock] · [货船玩法](../orbital-freighter.md) |

`HvPropulsion` 目前只有化学与四种魔法档。轨道船坞、母站、单人远征和货运各有自己的账本，船体服役记录目前只有船体/所有者/母站等身份，没有可安装的裂变、聚变或曲率引擎字段。普通、重型电梯的直线驱动和牵引井是电梯设施。高档零件已存在不代表对应舰船推进已接通。 [飞控配置][hv-propulsion] · [服役记录][forge-vessels] · [电梯制造路线](../39-lv-uhv-manufacturing.md)

## 五级发动机提案

地面起飞与返航优先保留化学级，现有电推进远征保留轻装路线。五级引擎从新造舰体或明确翻修后的轨道舰从事新任务，既有存档默认继承原路线。第一批任务面向无人货运，以可回收实物、真实签收和遥测报告提供验收与升级凭证。下表的航程与用途是建议上限，最终平衡依真实运单校准。

| 档位与推进器 | 装配、研发和关键新部件 | 首条路线与主要成本 |
| --- | --- | --- |
| **IV 裂变引擎 Mk I** | IV 组装机装配封装裂变能源盒、隔离承力架、工质调节总成、散热片、真空喷口。前置采用真实 L-10 回收数据及 C-20 签收，可在 IV 轨道发射港完成真空试车并生产点火记录。 | 轨道拖船跑地月货盘转移。确立工质舱、EU 启动、点火次数及冷却时间。停转或散热不足时等待冷却，靠泊由独立姿控完成。 |
| **LuV 裂变引擎 Mk II** | LuV 装配线研究 Mk I 成品与实际任务记录，新增可换封装盒、低温分流歧管、分区散热架、再点火控制器。LuV 干船坞提供长途货船翻修工位。 | 地月重载或近行星无人货船。提高同工质下的载荷余量和重复点火能力，保留周转冷却和翻修成本。旧货船的化学预算继续可用。 |
| **ZPM 热核聚变引擎 Mk I** | ZPM 装配线合成密封热核动力包、磁约束组件、启动电容、定向尾喷总成与展开散热翼。前置为 Mk II 的重载签收与独立聚变试验记录。氦三远征链可提供游戏耗材上游，经独立封装才成为舰用动力包。 | 木星体系的无人干线运输，或一次外太阳系勘探任务。按启动 EU、密封动力包、独立工质和散热余量结算长巡航，冷启动成本使短线继续适合裂变。 |
| **UV 热核聚变引擎 Mk II** | UV 装配线研究 Mk I 外太阳系签收，换装磁约束段、力场整形环、冗余散热面与备用动力控制总成。可接木卫三的交错叠芯作为制造链输入，既有氪级远征仍可独立制造。 | 扩大土星体系至冥王星货船的载荷和连续巡航窗口。按可用散热面确定持续出力，受损时降档航行或进安全等待。新增大吨位任务的单件成本低于 Mk I，最低派船成本高于 Mk I。 |
| **UHV 曲率引擎** | UHV 装配线研究 UV 深空实收记录与目的端测绘档案。新增成对曲率场环、惯性参考阵列、场锁稳压器、脉冲蓄能器和双端导航信标。专用舰安装曲率总成，同时携带可独立靠泊的常规推进级。 | 开放比邻星与巴纳德方向的新货运干线和后续载人快速转运。游戏定义巡航有效速度为 **1.0c**。出入场、预约、信标、场能和稳态维护单独计费，低阶单人远征仍可达原目的地。 |

曲率巡航时长从航线的星际距离和有效速度得出参考光行时间，再应用单独公开的游戏时间压缩和最短巡航时长。面板分别显示「有效速度 1.0c」「参考光行时间」「预计游戏航时」。巡航状态推进航段时钟和航线位置，近港实体按本地速度进出。开场前核验安全出发区、目的端信标、船体资格和足额备用航段，失锁时在已预约的安全轨道窗口退出，保留救援和退款选择。阶段表现、时钟压缩和可用航路都属于 IA 世界规则。 [当前星历距离压缩][freight-clock] · [跨站可见交接](orbital-handoff.md)

## 接入与验收

1. **从船坞入手。** 先给新船体或明确翻修后的舰记录引擎 ID、配方版本、工质仓、散热状态与挂装资格。旧舰无新字段时使用原有航程账本。IV 试验拖船复用现有生产/净空/服役链，从 IV 港启动一条实际地月运单。
2. **航段与资源由同一次预检决定。** 预检联合读取实际载货质量、航段、剩余工质、备用航段、EU、热状态、权限和泊位。普通船拆装或修理须在停靠且无活跃任务时执行。航次保存所用引擎、资源预留、航段时钟和目的地，重启或配置改变后恢复同一航次。化学氧化剂、生命保障氧和作为货物的氧继续各自计量。
3. **按一次实收记录发资格。** 复用货运实物签收，保存已扣资源、已到货和退款状态。同船并发派单、开航前取消、卸货满仓、重启后重试均应保持一次扣账及一次签收。失败时已有货物回仓，发货端无空间时留在运单托管。用任务报告记录货重、工质、EU、热状态和回收结果。
4. **再逐档启用载具。** 先验证无人近程 Mk I 与货船 Mk II，再验证两档外太阳系聚变运输，最后开曲率干线和既有远征的并存回归。母站迁移与载人作为独立能力验收，不能只借用货船完工凭证。两版均检查车辆拒配、旧化学与魔法存档、船坞在途恢复、动态权限、正常交付和回收复飞。美术复用既有安装硬点，按模块呈现喷口、散热翼、场环及安全距离。

[hv-propulsion]: ../../common/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvPropulsion.java
[hv-computer]: ../../common/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvFlightComputer.java
[forge-ground]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java
[neo-ground]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/launch/LaunchComplexMachine.java
[neo-recipes]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/propulsion/FlightRecipes.java
[forge-s50]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/LaunchComplexMachine.java
[forge-magic]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/ArcaneContent.java
[neo-propulsion]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/propulsion/Propulsion.java
[gcyr-fuels]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/gcyr/mixin/PollutionLegacyGcyrFuelMixin.java
[forge-station]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationService.java
[neo-orbit]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationOrbit.java
[neo-lunar]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/lunar/LunarSystems.java
[forge-yard]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/shipyard/OrbitalShipyardMachine.java
[neo-yard]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/shipyard/OrbitalShipyardMachine.java
[forge-freight]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java
[neo-freight]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java
[expeditions]: ../../common/src/main/java/cn/minerealms/ImmersiveAstra/expedition/Expeditions.java
[forge-interplanetary]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/InterplanetaryFreight.java
[neo-interplanetary]: ../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/freight/InterplanetaryFreight.java
[freight-clock]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/platform/forge/CelestialService.java
[forge-vessels]: ../../forge/src/main/java/cn/minerealms/ImmersiveAstra/shipyard/OrbitalVessels.java
