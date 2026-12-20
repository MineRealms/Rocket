# 空间站与航天器姿控推进研究

**设计稿，新增功能尚未实装。** 传统 RCS 提供快速姿态恢复，电推 RCS 用于缓慢精调与计划卸载。两条路线只给独立空间站和明确支持的 ZPM 前航天器提供可选加成。部分灾害会出现机动需求，玩家仍能暂停作业、等待恢复或避险。ZPM 起由已成型的姿控系统提供默认能力，无需额外安装或周期性加注 RCS。设备损伤和维修沿用[轨道站外勤与行星灾害研究](space-weather-and-hazards.md)。

## 现实依据

- **传统 RCS** 可以用冷气、单组元或双组元喷口。喷口装在离质心有力臂的位置，成对喷射可使总推力接近零，同时产生转动力矩。化学系统通常以较大的瞬时推力换取较低的比冲，适合脉冲响应。单组元分解与双组元燃烧需要不同储供系统。游戏可沿用已有燃料和液氧链，喷口响应由阀门和控制器的少量用电体现。 [NASA 在轨推进综述](https://www.nasa.gov/smallsat-institute/sst-soa/in-space_propulsion/)
- **电推 RCS** 用电加速工质，仍有反作用质量和有限扭矩。ESA 的 LISA Pathfinder 上，NASA 的胶体微推力器参与低噪声三轴姿态和微小平动控制。ESA 的 GOCE 则通过沿飞行方向的离子发动机连续补偿高层大气阻力，展示的是轴向低推力轨控。两者分别支持精细姿控和长时小推力的玩法，避碰能力仍取决于具体航天器与预警时间。 [ESA LISA Pathfinder 任务运行](https://www.esa.int/articles/about-us/directorates/operations/lisa-pathfinder-operations) · [ESA GOCE 离子发动机](https://www.esa.int/articles/about-us/directorates/earth-observation-programmes/futureeo/goce/goce-s-electric-ion-propulsion-engine-switched-on)
- **反作用飞轮与控制力矩陀螺** 用电即可改变和维持姿态。外界力矩持续作用时，系统可用的角动量余量逐渐耗尽，需要外部力矩卸载。现实中可用喷口或借当地磁场工作的磁力矩器。国际空间站平常用控制力矩陀螺，喷口可在对接等扰动和陀螺到达控制极限时辅助。游戏可把要管理的量压缩为仪表上的「飞轮余量」，到警戒线才安排一次卸载。 [NASA 制导、导航与控制综述](https://www.nasa.gov/smallsat-institute/sst-soa/guidance-navigation-and-control/) · [NASA 空间飞行基础](https://science.nasa.gov/learn/basics-of-space-flight/chapter11-2/) · [NASA 国际空间站问答](https://www.nasa.gov/international-space-station-frequently-asked-questions/)
- **撞击后的回正与交会前的规避** 有不同的结果。Sentinel‑1A 的太阳翼遭到小粒子撞击后，飞控自动回正，微小轨道变化可留给下一次轨道修正。国际空间站曾通过 Progress 81 推进器燃烧主动改变轨道，增加与预测碎片轨迹的距离。受太阳高能粒子影响时，猎户座方案使用舱内材料构筑避险空间。 [ESA Sentinel‑1A 工程记录](https://blogs.esa.int/rocketscience/2016/09/01/sleuthing-a-space-collision/) · [NASA Progress 81 避碰记录](https://www.nasa.gov/blogs/spacestation/2022/10/24/space-station-maneuvers-to-avoid-orbital-debris/) · [NASA 月球任务辐射防护](https://science.nasa.gov/science-research/heliophysics/how-nasa-will-protect-astronauts-from-space-radiation-at-the-moon/)

## 双版本已有逻辑

| 项目 | Forge 1.20.1 | NeoForge 1.21.1 |
|---|---|---|
| 载人重箭在轨姿控 | `RocketEntity` 在座舱固定且位于轨道时积分三轴角速度，操纵消耗归一化的 `rcs`，既有姿态保持会加大阻尼。离轨切入 SPS 逆行准备及主机点火。 [手操](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/rocket/RocketEntity.java#L549) · [离轨阶段](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/rocket/RocketEntity.java#L598) | `RocketEntity.control` 检查船主、实际乘坐和控制频率，`cabin` 在在轨、未靠港、释放姿态保持时消费 `flight.rcs` 并检查 `flight.power`。两者是旧飞行状态中的归一化值。 [操纵和姿态](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/rocket/RocketEntity.java#L143) · [飞行状态](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/rocket/HeavyFlight.java#L137) |
| 整站推进与存档 | `StationData.Station` 保存 UUID、燃料、电量和航程，`StationService` 校验站务和推进储备，地月转移的出发与捕获阶段扣推进剂。逻辑环绕天体在捕获结算后更新。 [存档](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationData.java#L121) · [出发校验](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationService.java#L174) · [燃烧结算](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationService.java#L357) | `StationService` 持有 `StationOrbit`，后者保存目的地、燃料与航程并处理指令和燃烧。转移前检查泊位占用、货运、着陆器、站体和气闸，航行扣真实燃料、液氧和 EU。 [站点状态](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationService.java#L29) · [指令与推进](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationOrbit.java#L103) |
| 可复用的物资与飞行入口 | 站端已有轻燃油、煤油、纯 RP‑1 和液氧供料。远征配方已有 IV 氩与 LuV 氙驱动器和工质电池。月面着陆器有 `LunarApproach` 的对准、推进和捕获阶段。 [站端资源](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationService.java#L322) · [远征配方](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/AstraIndustryRecipes.java#L80) · [接近逻辑](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/lunar/LunarApproach.java#L35) | 站端有独立的燃料与液氧槽，远征配方同样有 IV 氩与 LuV 氙路线。月面着陆器用自身推进剂和 EU 执行起降及接近阶段，需接 NeoForge 自己的阶段适配。 [燃料槽](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationOrbit.java#L19) · [远征配方](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/AstraIndustryRecipes.java#L76) · [着陆器](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/lunar/LunarCraftEntity.java#L210) |

当前站端的推进账本服务于已下令的地月转移。巡航安定时，暂未发现飞轮饱和、日常补轨、常驻 RCS 油耗或灾害诱发机动逻辑。远征驱动器、飞船上的喷口模型、现有泊位与着陆器阶段都只提供接入线索。两端的船坞档位有 EV 探测器、IV 接驳艇和着陆器、LuV 货船，适配仍由船型和飞行状态决定。 [Forge 船坞等级](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/shipyard/OrbitalShipyardTier.java#L8) · [NeoForge 船坞等级](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/shipyard/OrbitalShipyardTier.java#L8)

## 可选模块与进度

| 档位 | 选择 | 实际收益 |
|---|---|---|
| HV–EV | 基础飞控随站启用。传统 RCS 可从 HV 安装，EV 可用改良阀组。供料选已有兼容纯燃料和液氧，机动略扣阀门及控制电力 | 快速消掉大部分姿态偏差，尽早恢复精密观测或开放新接近。适合突然撞击和短窗口。有可用轴的喷口组才提供该轴加成 |
| IV | 可独立安装电推 RCS，建议用现有 GT 氩气供料和独立功率处理器。传统喷口可留作应急。IV 维修机器人在自己的维修机库解锁 | 电推适合稳态精调、长窗口回正、飞轮卸载。机库只负责外勤维修，飞控仍需有合适的推进装置及既有授权 |
| LuV | 可选氙微推，复用已有氙气供应链。是否有收益由其允许工质、功率和船体惯量决定 | 平稳长作业时更省工质。大货船或高惯量空间站仍保留化学短脉冲的优势，货运无需强制改装 |
| ZPM 及以后 | 由站点在用的姿控控制器或新造船的飞控档位识别集成姿控。安全维持和灾害回正走内置恢复模式，使用已有正常供电 | 新设备默认在可用档位恢复姿态。玩家可用旧外挂手动备用，基础功能无额外 RCS 油料门槛。硬故障仍维修，需平移避碰时仍由具备轨控的系统执行 |

档位取已投运的控制器或飞控规格，站内接入一根高压线、玩家持有高级零件或改装船停靠都不改变站级。老存档默认基础模式，无饱和积压和欠费，原有 RCS 数值照旧读取。老站升级安装可当场生效，取下或降级恢复到基础模式，只处理此后新动作。

- **空间站**首轮只适配可访问、已建成、独立驻留、具有合规外部安装点的站。绑定喷口局部朝向和喷流净空，在典型布局用预设的前后、左右相对舱段安装点表达三轴扭矩。结构与惯量先按站体规模或正式拼装舱段分档，悬臂变更后重算，避免逐格积分。旋转只改变逻辑朝向、姿态指示及适用设备的相对指向，站体方块、气闸、泊位和玩家坐标留在原位。由星历提供光源方向，首轮收益只用于显式适配的定向仪器或活动翼，避免改变整个站的基准供电。 [Forge 天体视图与光伏](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/platform/forge/CelestialService.java#L82) · [NeoForge 天体视图与光伏](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/platform/neo/CelestialService.java#L82)
- **航天器**建议首轮只开双版本载人重箭的自由轨道阶段，接入其实际角速度、姿态与应答接口。后续可逐船型加入 IV 载人接驳艇或着陆器的自由飞行段，单独验证返程与停泊。无人的探测器或货船、地表发射段、再入、起降、已停泊以及空间电梯与系缆端退出本轮适配。已停泊船分享本站预警，靠港后的真人下船才计入站点本地占用。升级仅影响事件回正与精调，已有手动 RCS、确认捕获、离轨和返航流程继续按当前版本逻辑走。

## 灾害需要哪种操作

| 例子 | 操作和结算 |
|---|---|
| 微粒撞击后轴线失准 | 面板显示偏差轴和撞击舱段。侦测仍能读数，但对准任务暂挂。传统 RCS 可快速回正，电推可用较长时间稳住。基础飞控仍会缓慢收敛。若撞坏光伏串或喷口，则单独保存一张维修单。回正后剩余损坏仍在，修好部件后还可在控制台单独确认姿态 |
| 可预报的碎片交会 | 首轮可只做预报、停止开启新的外勤和在安全区等待。后续给具备改轨能力的站或船开放「预对准 → 轨控燃烧 → 复核交会」。RCS 可缩短预对准。轨控模块另审 Δv、指向、时窗及去回程储备，执行后只改变该实体的逻辑轨道变量。固定轨道独立站可缩短暴露或暂停精密任务，等待交会结束。实际撞击仍由原站点事件流程决定 |
| 有方向的稀疏碎屑带、热负荷异常 | 经探测确认威胁方向后，把可转换的局部防护面转向风险，或把受影响光学设备转入受保护方位。小幅转向只降低对应外部支路的暴露，已有破损仍需维修。此项使用天体和作业区自己的暴露几何 |
| 太阳高能粒子、磁暴、遥测受扰 | 告警优先撤外勤、收机器人、进屏蔽舱并启用本地保护或备用传感器。确有方向约束的设备才开放保护朝向，例如有遮护面的光学载荷。粒子风险仍由环境与屏蔽决定，坐标和链路真实状态保留 |

默认事件副作用限于局部非关键作业。燃料告罄、超时、站点仅有基础飞控时，可继续选择避险、等待、补给或放弃本次作业的额外收益。已有货物交接、唯一出口、生命保障、救援与返程路径有优先权。工单由维修流程结清。之后的喷射仍走飞控授权。

## 操作、质量与资源预算

1. 在本站控制台显示当前参考朝向、角偏差、飞轮余量、三轴喷口可用性、预计完成时间及备用动作。选择「快速回正」「精调／卸载」或「保持安全朝向」，面板先报燃料、液氧、工质和 EU 的实际预计用量及余量。停机原因显示到具体项，例如「左舷喷口被堵，偏航轴不可用」或「返程储备不足」。船上由实际操纵席发命令。旁观者和只读白板只收状态。受损飞控保留安全恢复入口。
2. 建议用目标角误差、最大角速度、可用扭矩与站体惯量档位估算进度。飞轮余量只在有人的事件扰动或明确开启的精密任务中产生变化，静置无衰减。示例在负载 80% 时提示计划卸载、降至 30% 后结束。一次卸载锁定目标与轴，切换发动机时由同一任务重算余量。没有适配的外力矩来源时可退出精密任务，基础维持长期可用，下一有效安全窗可重试。
3. 传统 RCS 从独立分舱按配置扣纯燃料和液氧。可沿用现有站用体积比 `1 : 1.8` 作首轮校准，别把含氧化剂的预混燃料接入同一个槽。电推按工作刻扣 EU 和实际的氩气或氙气，按稀有流体管道或可充填封装件输入。两种供料方式映射同一个工质账本，拆罐仅退剩余实物。有限脉冲按小段整数结算，工质不足、停电或轴向失配时停在当前进度。完成前校验任务资源保留量，高于生命保障、返程及已承诺货运储备之后的剩余才可动用。 [现有燃料语义](../archive/34-material-chain-and-equipment-audit.md)
4. **首轮试玩标尺**可用同一中型站、同样的 8° 纠偏与受控停转来平衡路线。传统方案示例 8 秒，250 mB 纯燃料、450 mB 液氧和总计 640 EU。电推方案示例 40 秒，50 mB 氩气、128 EU/t，20 TPS 共 102,400 EU。8 秒、40 秒是资源足够、轴向可用的游戏时间。大惯量或多轴任务升高预算及耗时，静置为零，暂无充足数值样本可作为最终配方。超过警报时限时，确认前给出替代避险操作。旧船的归一化 RCS 余额保持独立，外挂消耗按实际发生的辅助工作另外记账。

IV 机器人从已授权维修箱提取真实备件，用独立 EU 预算执行外勤。先避开粒子危险、临近对接和喷流，再沿已验证路段作业。机械臂、舱外员或待归位机器人进入喷流区时，飞控挂起喷射并给出原因。机器人回库后重新校验机动窗口，无人站不会自行维修或继续耗电。IV 本地飞控可单独配置自动回正／卸载白名单和预算，默认关闭。重大避碰和改轨仍需站主显式确认。 [机器人设计与工单事务](space-weather-and-hazards.md#iv-自动维修机器人)

## 多人、持久化与验证

- **触发以真人所在目标为准。** 从服务端连接筛选活着、非旁观的实际玩家，排除两端假人和远程遥测。每个站 UUID 单独计时、抽签和通知。有人员的自由飞行载具用船 UUID，玩家在同一刻只占一处。船岸切换以实际离座、登船或到站确认提交。运输动画、其他站、单纯飞过保护区、强加载器和机器人均不建立占用。站保护区只作索引候选，继续校验实际舱段、站外作业带和访问权限。只有获授权玩家才可确认新机动。访客有预警和避险提示，只有访客时默认暂缓会留下账单的事件。 [Forge 站点候选](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationService.java#L62) · [NeoForge 站点候选](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationSystems.java#L347) · [Forge 假人过滤先例](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetryAssets.java#L146) · [NeoForge 假人过滤先例](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetryAssets.java#L173)
- **无人即暂停本地灾害、姿控辅助和机器人。** 停止新抽签、工作刻和新扣费，存下事件与阶段剩余刻数、已消耗量、姿态和剩余任务量。已实际喷射的推进剂留在已消耗记录，未开始的储备解除或保存为持久预留。再上线不回补运行刻，已过期的外部预警重新评估，原工单仍可修。重连、断电、转站或换控制员时撤销旧输入和自动指令租约，动作可在重验后恢复。既有货运和已承诺的正常航行按各自状态机继续。
- **权限与动作互锁。** 安装维护沿用工程权限，航空操作要求站主或站主授权的在场乘员，取货仍检查货权和显式供料许可。开始与每段结算再验占用、控制器、通路与泊位/货运状态。进行对接、靠泊、着陆、地月转移、运单交接或玩家/机器人在喷流方向时，姿控作业等待。灾害动作不能强行释放泊位或中断飞行的进入安全状态流程。环境预报只供 UI 与事件控制器查询，查询不会拉区块。 [Forge 泊位](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationBerths.java#L39) · [NeoForge 泊位](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationBerths.java#L39)
- **服务端单笔消费入账。** 以站或船 UUID、目标安装代次、服务端修订号、事件号及操作号标识任务。同一目标同一时刻只能有一个姿控操作，手动、自动和双客户端重发争同一执行权。使用持久预留记录，按已完成工作段一起提交资源变化、姿态进度和最后结算序号。中断时释放未消费的份额，外部库存需先转入可重放托管账，模拟成功只作为预检。客户端以快照、修订增量和受限 FX 显示同一结果，旧包、跨站包、撤权和卸载后残留指令应被拒绝。
- **建议验收**用同维度地球 A/B 站及月球 C 站，仅在 A 放真人并固定事件种子，确认 B/C 无新判定或扣费，换人或多人在 A 时仍只创建一个机动。固定同一姿态偏差分别比对基础、传统、电推和 ZPM。测试喷口堵塞、液氧不足、日食断电、返程预算不足、交会时窗短、靠港前后、同刻并发、转让和中途重启。模拟在一段用料结算之前与之后分别崩溃，核对实际支出和任务推进各只结一次。两端分别重跑原重箭手操与返航、着陆器、整站地月转移、货运泊位与电梯，测试旧存档升级及四类事件的适用范围。

建议首轮在双站隔离用例上演示「撞击造成指向偏差 → 用任一可用方式回正 → 独立结清外壁工单」，再接自由轨道载人重箭。带 Δv 的碎片规避和长期陀螺卸载可分别扩展，避免把日常生产绑定到周期性耗材。
