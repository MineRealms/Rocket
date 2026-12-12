# 火箭、发射台和航天生产就绪报告

2026-12-12。审计范围为本地 `feature/station-lighting-and-crew-access` 工作树，HEAD 为 `87aed0e`，包含本地未提交的代码。计数按玩家可制造的 Rocket 发射场和可组装的地面运载器型号。测试命令生成的展示实体、图鉴中的规划型号、GCYR 自带运载器、返回舱、转移级、登陆舱和返航卸货台另计。

## 数量和实际用途

**4 种实际注册的发射台，4 种可从地面组装发射的火箭。** 规划的第五套为 H-40／LP-3。C-20 的载人、试飞、施工、补给、维修和货运属于同一型号的任务模式。X-60 系列包括普通 UV 太空电梯和重型 UHV 太空电梯，见[电梯设计](34-heavy-space-elevator-design.md)。

| 发射台 | 运载器 | 当前生存入口和实际用途 | 生产判断 |
| --- | --- | --- | --- |
| LP-0 `proto_launch_pad` | P-01 | HV 试车架认证后组装。无人探空，回收飞行数据并分析，解锁 L-10 的制导前置。 | 可作为主线前置。专服曾用 GT 装配机制造套件并实飞，验证载具重启续飞。 |
| LP-1 `light_launch_pad` | L-10 | HV 无人入轨试飞，完成分级、离轨和回收。入轨数据是 C-20 的前置。 | 可作为主线前置。当前没有 L-10 专属卫星部署和常驻运营任务，也不能承运发货总线的商业航线。 |
| LP-2 `medium_launch_pad` | C-20 | HV 主控和套件。有无人验证、S-0 建造、载人、补给、维修和地球轨道货运。载人仍需真空试验与无人 C-20 入轨返航证明，允许飞行员额外邀请一位有目标站权限的乘客。 | 地球轨道物品货运有完整专服回归，可接入生产。载人地月和双客户端流程需单独验收。 |
| LP-4 所指的超重型发射场 `launch_complex` | S-50 | 代码注册名是 Launch Complex。保留传统载人地球往返，也能在空载乘员、已装货加注时提交 UHV 重型电梯建材任务。 | 有历史载人往返和分段货运证据。整线自动化、进度门槛及正式建设玩法仍需收口。 |
| LP-3 | H-40 | IV 重型运力，首批用于大型舱段和整批地球轨道货运。 | [规划](51-h40-lp3-design.md)。 |

[HV 注册](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvMachines.java#L22) · [超重型发射场注册](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/LaunchComplexRegistration.java#L32) · [研发目录](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/core/progression/ProgressionCatalog.java#L20) · [HV 首航验证](27-hv-first-flight.md) · [超重型载人往返记录](23-d0-provider-implementation.md)

## 已经形成的闭环

**HV 前置研发。** 实际 GT 试车 → P-01 探空回收和数据分析 → L-10 无人入轨、离轨和数据分析。历史专服验收投入测试提供的 GT 上游原料，由真实装配机生产两型套件，分析凭证来自实飞。当前代码的飞行和进度断言也通过。

**地球轨道物品货运。** 按库存缺口自动发单，地面 EV 成型机通过 GT 锡管向发货总线供料，第一趟 LP-2/C-20 在地球轨道站实卸 2 块耐压层板，轨道 IV 装配舱产出 4 块热控板，第二趟 C-20 将产品送至地面返航对接中心。专服验证了断电着陆后保货、供电后一次性卸货、实物入库、返回舱回收与收货信号，其他回归也覆盖了断点重启、取消、满仓返货和备用发射台选择。测试世界预置设施及部分物料，并加速飞行。回收舱有 HV 翻修配方；当前示范用了预备套件，尚缺「翻修这件返回舱 → 做成下一套 C-20 → 下一趟实飞」的回归证据。当前地图的角色是加工、运输及签收闭环；持续运营还要供给车辆套件、推进剂、电力和各道加工的消耗品。[货运操作](42-freight-dispatch.md) · [专服用例](../tools/server_fixtures/orbital_freight/README.md)

**S-0 施工和地月往返。** 本轮用独立专服复跑，110 项游戏内检查与 43 项脚本检查全部通过。三趟 C-20 送齐材料，成型 844 单元的 S-0，另外一趟无人验证及一趟载人飞行。月轨重启比对的 28 个字段全部保留，同一站点完成登月、取样、回轨、返地、再入与回收。测试预置了资格中的 HV 前置、套件、材料和资源，使用 FakePlayer 并显式下船。已有真实客户端验收分别覆盖 LP-2 通行，以及从预置月轨出发的站体直连 12 项和 C-20 鼻端对接 14 项。两条月轨专服分段分别通过 29 和 30 项。 本轮地月整链日志与报告 `lunar-program-20261212-163441.json` · [LP-2 通行](33-lp2-elevator-integration.md) · 站体路线实测 `station-client-test.json` · C-20 路线实测 `carrier-client-test.json`

## 仍影响正式投产的缺口

| 流程 | 当前缺口与开放范围 |
| --- | --- |
| **S-50 的等级与启用条件** | 进度目录写 LuV，实际套件是 EV 电路参与的工作台配方，大型 GT 发射台也是 EV 配方。重型电梯目标由 GT 的 `machines.highTierContent` 开启，发射场投产还要求 Assimp 拟合碰撞就绪。按 LuV 宣传或把它作为默认生存主线之前，先统一配方、资格、发射台成型提示和任务可见性。 [套件配方](../forge-1.20.1-47.4.29-mdk/src/main/resources/data/immersiveastra/recipes/launch_vehicle_kit.json) · [大型发射台配方](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/AstraIndustryRecipes.java#L94) · [地面联锁](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/LaunchComplexMachine.java#L190) |
| **UHV 建材施工** | S-50 实体测试分四次签收 128 块，轨道终端自动施工结束，保留余料并验证了历史记录。测试把舰船直接置于滑行段，写入订单，回收历史也用测试入口写入，尚缺由真实成型发射场通过配方、装配、加注、装货、节点发射、真实卸货与回收，再接通电梯动力井、车道并实际运送货物或乘客的连续验证。节点当前只接受 S-50 的电梯建材发射，组装、加注、暂停和回收仍要用地面面板；节点中的 S-50「已对接」按建材签收返回，告警应使用真实签收事件。 [测试的起始条件](../tools/server_fixtures/orbital_freight/fixture/S50FreightFixture.java#L33) · [节点发射分支](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java#L330) · [电梯施工说明](34-heavy-space-elevator-design.md) |
| **普通 UV 电梯投运** | 地面提交材料即可自动成型轨道终端，故障回归覆盖了施工障碍修复和原址重建。还需要单列生存配方、两端终端、动力井供电及有货收发的完整验收；火箭的返航日志只证明火箭路线。 [施工与重建](34-heavy-space-elevator-design.md#当前实现) · [设施覆盖](45-workflow-machine-coverage.md) |
| **载人资格面板可能卡住** | 代码核对发现，HV 遥测台启动认证时接受任意符合条件的已回收无人 C-20 航班，包含已入轨回收的施工或货运。账本最终签发只认 `UNCREWED_TEST`。玩家仅有施工或货运记录时，面板可先投入 200 tick × 480 EU/t，随后等待一个始终拿不到的证书并维持运行状态。两处应使用同一资格判断，并在启动前提示执行无人试飞。 [面板判定与签发调用](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java#L457) · [账本签发规则](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvProgramData.java#L44) |
| **S-0 建站尾船占用全服飞行名额** | 未送齐时施工船会自动返地；料齐的最后一艘 C-20 在站成型后留在轨道，地面 LP-2 仅解除绑定。代码继续将该任务标为 `active/ORBIT`，全服 16 个 HV 活跃飞行名额没有排除已完成施工的停车任务。按这一逻辑，累计达到上限后会拒绝新航班。应先确定尾船回收或停放规则，并单测至少 16 个已完工站点后的新发射。 [地面解除绑定](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java#L240) · [轨道停泊](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvRocketEntity.java#L535) · [全服名额判定](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvProgramData.java#L86) |
| **C-20 首次载人生存地月往返** | 本轮整链专服已跨过此前 `DEPLOY_LANDER` 阶段的测试供料空引用并完成地球回收。正式生存验收还要由普通玩家连续走完关键件制造、载人资格面板、真实舱口和重连、带样本回地分析。双真实客户端的驾驶员与乘客跨维度以及队伍隔离需要另验。 此前失败记录 `lunar-program-20261212-010419.json` · 当前整链通过记录 `lunar-program-20261212-163441.json` |
| **C-20 货运行网扩大** | 当前火箭路线要求主世界与 READY 的地球轨道 S-0；月球、火星和空间站对空间站没有同类自动航线入口。库存触发的真实物品路线有实测，持续翻修复飞、两队并发、多个 LP-2 同时周转以及可选 AE2 或流体端到端应分别验收。普通旧 JSON 里的 `cargo_handoff` 已锁定，运行需要 GT 管道等实体交接。 [路线验证](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L906) · [旧节点处理](49-pipe-automation-design.md) |
| **真实节点能控制的范围** | LP-0/1 可运行无人地面动作，LP-2 可提交受支持的无人试飞及通过航线发货。LP-2 的节点「组装」指定站点后走无人试飞模式；建站、补给、维修和载人之间的任务选择仍有专门的控制面板。Pad 远程查看任务和信号的能力已经过客户端验证。节点的 S-50 指令限制与队伍控制权限要在任务和卡片上明确。 [LP-2 工作流动作](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java#L165) |
| **暂时没有生产入口的玩法** | H-40／LP-3、L-10 卫星部署及返修、C-20 独立油船和在轨加注、S-50 通用批量补给、多行星自动航线。遥测可以读取 GCYR 已部署卫星。S-50 普通生存出舱检验仅允许地面待发和落地阶段，现状没有载人站船互通的正式路线。魔法推进为现有火箭的可选推进配置，亚尔夫海姆通过单独导航器入口开放。 [卫星读取](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetrySatellites.java) · [S-50 出舱限制](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/rocket/RocketEntity.java#L394) · [亚尔夫海姆入口](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/AlfheimTravel.java) |

## 开放顺序和验收条件

1. **基础主线可开**。保留 HV 认证、LP-0／P-01、LP-1／L-10、LP-2／C-20 地球轨道站及物品货运。玩家领取的任务说明写清额外的加工和能源需求。加速专服的耗时只能用来判断状态正确，产能使用游戏正常速度实测。
2. **修生存进度和多人容量，再验收地月主线**。统一载人资格的两处判断，明确末班施工船的回收或停放规则。再用同一个普通玩家从真实 HV 配方和资格开始，建站、走电梯登舱、进站、出入登陆舱、采样、月轨重启、回地回收、用样本产出分析数据。核对材料消耗、乘员位置、凭证和任务 UUID。
3. **S-50 建设按实际电压开放**。先确定 LuV 运载器与 UHV 施工的不同门槛，再用真实发射场完成四趟正常建材任务、动力井上线和首次车道运输。用断电、重启和更换发射台验收账本，并判断哪些动作由节点承担。
4. **规划型号和未实现任务继续标规划**。生产任务与科技树以已有入口和回执为准，避免用目录描述或已有模型提前发放解锁。

Gradle `check` 覆盖进度、HV 飞行、月球交会与电梯碰撞，另有 16 项 launch Python 检查通过。X-60 归类调整后的 `verifyProgression` 通过 140 项。运行报告和截图保存在本地验证目录，可通过仓库中的用例重跑。历史材料证据包括 C-20 实体生产线日志 `supplydemo.log` 和 S-50 分批续跑日志 `s50resume.log`。
