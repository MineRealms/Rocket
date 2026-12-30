# 68　小行星带 · 舰载激光炮调研

2026-12-16 · Forge 1.20.1 / NeoForge 1.21.1 · 基于 `feature/entity-asteroid-belt` 的 `01988b3` 和本地格雷武库工作区。已接入首版。本文保留最初的离线抽样与设计取舍，现行规则以本页「首版实现」及[格雷武库说明](../armory/README.md)为准。

[工业美术规范](67-armory-industrial-art.md) · [岩体待办](61-asteroid-backlog.md) · [主带灾害](64-belt-hazards.md) · [飞船接驳](vessel-docking.md) · [格雷武库](../armory/README.md)

## 首版实现

- IV 沿用 `mrarmory:laser_cannon`，LuV 为 `mrarmory:luv_laser_cannon`。方块、GT 配方、服务器计时、放置者 UUID、三个模式、地面电池、PvE 效果、粒子和操作台都在格雷武库内。见 [LaserStation](../armory/common/src/main/java/cn/minerealms/armory/LaserStation.java) 与 [LaserMenu](../armory/common/src/main/java/cn/minerealms/armory/LaserMenu.java)。
- 两个加载器分别通过 `ModList.isLoaded("immersiveastra")` 和 [VesselWork.serviceV1](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselWork.java) 的接口签名检查启用船载能力。保留地面版的注册与配方。既有三项轨道支援仍使用原来的 IA、GCYR 和支援接口检测，舰载模块不额外检查 GCYR。
- 采用没有物品栏的方块实体，在船内世界正常计时。地面缓存、所属和模式保存到方块 NBT。安装时不改动原船机架、发动机或货舱识别规则。船主需在舱内或船外 24 格内。驾驶台按船体局部坐标列出设备。船主可通过 [VesselWork.manageV1](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselWork.java) 打开本人放置的模块，服务端在每次操作时复核权限和距离。船员可翻页查看，不能从驾驶台修改模式。
- [舰炮读数](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselLasers.java)由真实计时器每 20 tick 刷新。驾驶台只为当前选中的设备附带 8 个整数，显示船内局部坐标、三个模式、当前状态、可用电量及上次成功作业。手动驾驶保留状态和余量提示。遮挡、领地保护或作业冲突合并提示，清障成功不保证航路可通行。
- 遥测仪表盘、信号页、工作流和数字白板按船籍 UUID 及局部挂点识别设备，最多列出 32 门有读数的舰炮。中心须有权查看船主资产，读者须在船员名单内，白板还会检查作者。共用遥测墙按中心缓存，故不推送个人舰炮读数。查询不加载区块、执行作业、花费舰船能源或更改设备。工作流可把“遥测数值”接到比较节点，沿用信号输出端口。
- 缓存不存盘。拆机、换机、卸载、撤权或超过 40 tick 未刷新后不再提供旧值。武库找不到兼容接口时仅本地菜单显示状态 7，IA 没有样本时显示无读数或隐藏该来源。关机有明确的状态码 0。

| 白板和工作流指标 | 含义 |
| --- | --- |
| `laser_state` | 0 关闭、1 待命、2 队列忙、3 电力不足、4 暂停、5 已清障、6 已防卫、8 遮挡、保护或作业冲突 |
| `laser_route`、`laser_area`、`laser_guard` | 航路、范围和防卫开关各为 0 或 1 |
| `laser_eu` | 当前船电量扣除返航预留及 500,000 EU 后的余量，最低为 0 |
| `laser_last`、`laser_age` | 最近成功作业码 5 或 6 及距今游戏秒数。尚无成功记录时分别为 0 和 −1 |

- 航路模式按当前平移方向和当前姿态复核船体碰撞，范围模式可在静止时工作。首版不预测船体下一秒的旋转。只处理已加载且完好的孤立碎岩。一次成功最多清 81 个体素，按每格 512 EU 计费。敌怪模式单次有效响应 4,096 EU。全船成功作业共享 20 tick 间隔。
- [DebrisWork](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/DebrisWork.java) 和 [AsteroidShape.Edits](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/AsteroidShape.java) 批量写入现有分区位图，逐格向两端平台报告真实外部世界的保护事件，任何一格被拒绝就放弃整块。没有替换手持采矿入口。
- IV 和 LuV 采用自绘贴图和独立静态模型，随船体网格投影。原环形模型移至 [UV 日冕发电阵列](../armory/README.md#uv-日冕发电阵列)，由 [SolarRenderer](../armory/common/src/main/java/cn/minerealms/armory/SolarRenderer.java) 绘制。使用 `py -3 tools/armory_optics.py` 和 `py -3 tools/armory_instruments.py`（Pillow）绘制图集、法线、反射、粒子和光环材质，再用 `blender --background --factory-startup --python tools/armory_lens.py` 将自绘贴图打包进 GLB。底座每格 128 像素，512×512 图集按面长宽划分，边缘外扩 8 像素。兼容模型独立使用 64×64 展开贴图。可用 `blender --background --factory-startup --python tools/preview_aurora.py -- <输出目录> --solar` 生成几何预览。预览直接读取相同的 UV 和颜色贴图，布光与游戏不同。

## 首轮设计与调查

建议第一台做成 **IV 舰载清障激光炮**。去主带的第一艘 IV 飞船就能装。默认只处理当前航路上的独立小碎岩。驾驶台另有「范围清障」和「敌怪防卫」两个开关，玩家可分别开启。三项都能独立关闭。进入停泊、对接、跨维、船损瘫痪、无人值守或权限失效状态时暂停。

例如船头向前、船体向左漂移时，左舷外有一块两格半径的硅岩碎块，正前方有一座矿井。驾驶台应标出左侧碎岩，清理后船体继续漂移。矿井和它的碎岩带保持原样。遇到主岩、建筑或未加载空间，保留原有碰撞和停车逻辑，明确显示原因。**清障失败时飞船绝不能穿过去。**

### 初版游戏设定，留给试玩调整

| 项目 | IV 首版建议 | 理由 |
| --- | --- | --- |
| 航路清障 | 默认开启，在已加载的 32 格内处理将与船身相交的合格碎岩 | 船身可扩建、翻滚和横移，不能只看驾驶员的准星 |
| 范围清障 | 船主单独开启，自动处理同范围内所有符合条件的可见小碎岩，每次处理一块 | 适合停船作业与维护周边空间，避免沿途清空整片景观 |
| 敌怪防卫 | 默认关闭，开启后只对游戏中已与本船成员发生敌对的怪物生效 | 中立生物、任务人物、其他玩家和其他船只不受影响 |
| 并行与耗电 | 首版每船共用一个作业队列，先按每秒最多清一块试验。按实际清除体素数计 EU，空转不扣作业电 | 先看多人环境的卡顿、同步和驾驶体验，再定正式数值 |
| 避让与掉落 | 遮挡、保护区、正在采掘或无法确认归属时跳过。碎岩仅有消散特效，无矿物、物品或经验掉落 | 不替代采矿，不切走别人正在施工的表面 |
| 高阶草案 | LuV 提供更清晰的三维障碍预览，ZPM 可接入多处外置模块，UV 增加舰队共享的只读空域标记 | 先验证单船，后续再决定是否扩展。升级不解锁删除遗迹或其他飞船 |

32 格为 Minecraft 玩法试值，不保证在所有船速下都来得及清障。面板应给出当前能否通过的结果，不能把尚未清掉的碎岩画成可安全通行。

## 小碎岩和小型主岩是两类对象

[AsteroidEntity](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/AsteroidEntity.java) 是临时投影。[Asteroids.World](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/Asteroids.java) 根据玩家和舱内观察者更新订阅，必要时甚至会把投影挂在观察者所在区块。**实体坐标、包围盒和 UUID 都不能表示眼前这一块碎岩。** 直接丢弃实体不会清掉碰撞数据，重建时还会再次显示。

[AsteroidShape](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/AsteroidShape.java) 将主岩、矿脉、孔洞和两族碎岩放在同一份局部体素场中。第一族是半径 1～6 的散块，第二族来自 [BeltField.arc](../common/src/main/java/cn/minerealms/ImmersiveAstra/expedition/BeltField.java)，通常半径 1～3，少量大碎块可到 8～11。主岩名义半径从 9 格起，**大小区间会重叠**。筛选时必须保留生成来源，不能用一个直径阈值判断。

### 12 个种子的离线抽样

沿用 [BeltSamplingAudit](../tools/server_fixtures/docking/compat/BeltSamplingAudit.java) 的范围。以 JDK 17 运行 `BeltField.NEW`，种子 0～11，X、Z 各 ±12,000 格，排除两轴均在 ±2,000 格以内的中心区域。使用当前生成器、遗迹布局和从源码提取的 `AsteroidShape` 几何部分，先做 `external(raw)` 再生成形状。移除离线用不到的 Minecraft NBT 依赖，编辑集为空。只统计生成几何，不含存档改造、玩家、区块可用性和权限。并未启动游戏服务器。

| 抽样对象 | 计数 | 对玩法的影响 |
| --- | ---: | --- |
| 主岩总数，其中带地点 | 8,392 / 153 | 和 61 号文档的新布局统计吻合 |
| 生成的附属碎岩 | 83,182 | 一颗主岩可以对应多块碎岩 |
| 所有半径 1～3 的碎岩 | 76,867 | 半径虽小，仍可能互相贴合 |
| 限无地点的碳质与硅质主岩，半径 1～3 | 55,961 | 排除冰、金属、异常物质和遗迹周边 |
| 再排除相接、混材、重叠的候选 | **51,219** | 分布在 6,112 颗主岩周围。约占全部碎岩的 61.6%，不是飞行途中实际可清除率 |
| 半径 9～12 的独立主岩 | 1,647 | 需要另立规则，不能按散块处理 |
| 其中无地点的碳质、硅质主岩 | 1,232 | 其中 892 颗含矿，约 72.4%。非空体素数最少 557、中位 2,781、最多 6,636 |

| 附属碎岩半径 | 未开采体素数 | 通过离线筛选的数量 |
| ---: | ---: | ---: |
| 1 | 5 | 18,012 |
| 2 | 31 | 17,209 |
| 3 | 81 | 15,998 |

复核时逐个遍历形状内两族 `Piece`，在其局部包围盒内按 `dx² + 2dy² + dz² ≤ r²` 枚举占用格。要求所有格的 `material` 与碎岩一致，外侧 26 邻域没有其他实心体素，再剔除同一主岩内与其他碎岩的同度量包络重叠或相切者。主岩按局部 `±range()` 立方体统计材料非零的体素，以材料编号大于 5 识别矿脉。样本没有检查其他主岩、真实方块和现场实体，运行时仍须跨对象复核。

**建议将玩家说的“小行星实体”分成两步交付。** 第一步清上表三档附属碎岩。第二步单独研究半径 9～12 的无矿主岩，先在驾驶台高亮，默认绕行。整颗主岩可能已有矿洞、施工面和玩家设施，禁止自动吞掉矿脉。即使以后允许清掉主岩，也要保留周围独立碎岩、玩家建筑和历史采掘记录。

## 对接代码前要解决的五件事

### 1. 舰载模块属于哪一边

建议 IA 管理船体、主带岩体和世界写入，格雷武库提供可选的设备、工业配方和显示资源。沿用 [Armory.space](../armory/common/src/main/java/cn/minerealms/armory/Armory.java) 的可选联动思路，增加独立的舰载能力检查。当前接口只会调用 `BeltWeather.support`，不能代表已装舰载模块。此处最初考虑把舰载配方也放在三模组联动下。首版已改成保留独立配方，单独检测 IA 接口。移除可选模组时保留能安全保留的注册项，缺少能力就停用，回装时检查旧船。

[VesselEquipment.id](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselEquipment.java) 只认 `immersiveastra` 命名空间。直接放一个 `mrarmory` 方块，当前船体缓存读不到。建议用独立的方块标签与版本化接口识别，不放宽旧的引擎和机架识别条件。首版采用普通方块和船籍状态，暂不引入独立物品栏或随船 BlockEntity。结构版本变化时才重建挂载点缓存。

### 2. 舱内玩家和外部岩体不一定在同一世界

[Vessels](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/Vessels.java) 的舱内施工坐标、外部投影、姿态和速度分开维护。清障以外部世界坐标为准。可复用 [VesselDynamics](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselDynamics.java) 的船体几何和现有碰撞检查思路。驾驶台预览与服务端结果要用同一套坐标变换。不能在舱内存储地块上查找太空物体。

现有 [Asteroids.mine](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/Asteroids.java) 专为手持采掘编写，检查玩家所在世界、眼睛距离、工具、方块、权限和掉落。保留原方法，另设有范围限制的主带清障操作。双端 `SalvagePlatform.breakAllowed` 当前从 `p.serverLevel()` 构造事件，直接传入舱内驾驶员会拿错世界。必须验证保护模组收到的是真实主带位置和正确的操作者。没有可确认的外部授权时只显示障碍，不更改岩体。

### 3. 一次清完，所有客户端一致

- 只修改 [BeltRegions.virtual](../common/src/main/java/cn/minerealms/ImmersiveAstra/expedition/BeltRegions.java) 返回真的区域。旧方块式小行星、迁移边界、教学区和地点岩体均跳过。检查附近区块已加载、世界边界、真实方块、流体、方块实体、施工面和人员。不能因为底层方块是空气就假定可清除。
- 候选由主岩中心、碎岩局部中心、半径与材料区分。服务端重新确认全部格的来源与归属。与其他主体、碎岩、玩家工程、货舱、突袭艇或作业中的采掘记录有冲突时整块跳过。只要出现部分缺口，首版视为有人作业。
- 在服务端主线程完成同一碎岩的最终复核、编辑与扣电。两船争用同一块时仅第一次成功者扣费，不生成掉落。所有修改写入 `ia_asteroid_edits`，不向世界放置空气方块，也不销毁投影。
- 当前 `Edits.cut` 每格复制一次 64 个 long 的位图，`World.change` 每格通知一次。建议按受影响的 16³ 分区批量合并，保留原有孔洞，每区替换一次位图。复用已有的 `edits` 分区快照协议。半径 3 的完整碎岩若逐格通知，每位观察者会收到 81 条更新。优先把涉及的分区合并在一条消息里，并实测包大小和网格重建耗时。样本中 25,245 块跨越多个分区，最多跨 8 区。两版 [Forge 客户端](../forge/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/AsteroidClient.java)与 [NeoForge 客户端](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/belt/asteroid/AsteroidClient.java)都要检查邻接网格、舷窗和重新订阅。
- 岩体存档与船籍能源分开保存。正常同 tick 的防重复扣费不能证明断电时跨文件一致，故障注入测试前不承诺这一点。异常恢复优先保留玩家已有改动，避免重复扣费。

### 4. 敌怪与主带事件

[GearItem](../armory/common/src/main/java/cn/minerealms/armory/GearItem.java) 的手持激光依赖 `Enemy` 和玩家视线。主带的 [BeltActor](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/life/BeltActor.java) 通过两端 `BeltActorRig` 继承 `PathfinderMob`，没有实现 `Enemy`。它自行维护遭遇、接触对象、携货和安抚状态。手持逻辑还依赖玩家所在世界，不能直接套在舱内驾驶员身上。

| 对象 | 首版处理 |
| --- | --- |
| 漂光鳐、动物、驯服生物、村民、友方 NPC、玩家 | 始终排除 |
| 岩隙螨、失联检修机、裂隙浮游体 | 由 IA 提供只读的当前敌对状态，仅在与本船成员发生敌对时允许 PvE 互动 |
| 舱外劫掠者、短艇驾驶员 | 检查所属遭遇和当前敌对状态，已平息的战斗立即停止 |
| 拾荒搬运工与任务货箱 | 首版排除，防止干扰 [transferRecord](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/life/BeltEncounters.java) 的唯一任务物品结算 |
| 普通 MC 敌怪 | 保留同盟、所属、激光免疫、难度、伤害事件与可见性校验，未知中立模组生物默认排除 |
| 玩家船、无人货船、劫掠艇船体、可打捞结构 | 不属于敌怪或自然碎岩。不得删除或改写船籍、库存、货舱和附属实体 |
| 陨石雨 | [BeltWeather](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/BeltWeather.java) 可在船上有人时生成来袭岩体，飞船停稳时也可能遇到。来袭路径、天然小岩体与舰载激光清障各有判定，拦截范围需按[恶劣环境](64-belt-hazards.md)分别验证。护幕、维修与避让仍适用 |

船内玩家和主带怪物可能不在一个维度，现有 `BeltActor.eligible` 也会排除异世界玩家。首版应明确展示“舱外队友受到威胁”这一场景。若要让生物主动威胁飞船本身，另做船只敌对事件，不能把附近所有生物都强制改为敌对。主带怪物与原版怪物分别回归测试。

### 5. 供电、值守和显示

- 只在主带、已配对、`LIVE`、`FREE`、设备在线且本船有人值守时工作。队伍成员可查看，首版仅船主可改模式。沿用 [VesselLedger.Ship.member](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselLedger.java) 的船员名单。空间站访问权、FTB Teams 队员身份和舰载设备管理权不能自动等同。
- 优先保留 `VesselNavigation.reserve`，并为现有 [船损系统](64-belt-hazards.md) 保留 500,000 EU。建议两个额度分开预留，实际费用只在成功修改时结算。低电时面板显示暂停原因。
- [Vessels.update](../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/Vessels.java) 有静止提前返回。范围清障和防卫需要在该返回之前处理，否则停船后会失效。舱内外同时观察时按船籍去重，不能按玩家人数重复执行。
- 驾驶台显示三个独立开关、供电余量、最近一次结果和阻塞原因。数字白板、遥测与信号网络只读。低特效模式用短促线段和轮廓提示，正常模式加冰晶粉尘或岩屑。遵循 [67 号美术规范](67-armory-industrial-art.md)，白灰漆面、金属检修盖、低亮状态灯，检查舷窗内外和 RocketFlow 开关。
- 不常驻加载区块。空域查询先用现有空间索引，避免每 tick 枚举球体内全部方块。空闲或候选为空时降低查询频率，多船分散到不同 tick。为每船限制候选检查和分区编辑量。

## 验证顺序

| 轮次 | 核心场景 | 通过条件 |
| --- | --- | --- |
| P0 只读观察 | 左右漂移、倒退、翻滚、船体扩建、静止、低视距与舱内外同时观察 | 预览与实际碰撞一致。无设备时不增加后台工作，没有任何世界写入 |
| P1 清障 | 三种半径、分区边界、玩家先挖一格、两船竞争、旧档、保护区、停服重启 | 保护对象零误删，无重复扣费，所有玩家看到相同缺口，重访不再撞隐形墙 |
| P2 敌怪防卫 | 主带各物种、舱外成员、停战、携货、友军、激光免疫、第三方取消伤害、撤权与离线 | 正确区分敌我，任务记录与掉落不重复，和平难度不产生战斗 |
| P3 显示与规模 | 两个版本各测单船、4 船、16 船，空域与密集矿场各一轮 | 对比关闭时的服务器 MSPT、客户端帧时间、网络包量、区块票、GC 和卸载残留。分别记录普通渲染与 RocketFlow |

[联测用例](../tools/server_fixtures/docking/java/audit/VesselWorkAudit.java)在独立测试存档内构造精简船籍和舱外投影，通过武库真实方块的计时器调用服务端接口。此用例覆盖船内外世界交互，不覆盖完整 GT 飞船装配、真人驾驶、多人网络开销或客户端帧率。

在 `asteroids` 与 `asteroidsResume` 两轮中加载格雷武库。首轮检查日志包含 `MODULE_AUDIT READINGS PASS`，核对船籍与挂点隔离、七项读数、读数不扣费、作者与读者权限、撤权、过期及同址换机。重启后核对 `MODULE_AUDIT RESTORED`。缺少武库时会跳过这组检查，通用岩体用例通过不能替代这两个标记。
