# 火箭、发射台和航天生产就绪报告

2026-12-12。审计范围为本地 `feature/station-lighting-and-crew-access` 工作树，HEAD 为 `87aed0e`，包含本地未提交的代码。原有实测按该基线保留。型号、配方与工作流按 `9117cb1c` 的双端源码复核，LP-2 服务任务、S-50 建材和 ME 桥另按当前源码更新。后续验收见[专服回归记录](audit/p0-p2-ecb88c6e.md#服务器与存档)。计数按玩家可制造的 Rocket 发射场和可组装的地面运载器型号。测试命令生成的展示实体、图鉴中的规划型号、GCYR 自带运载器、返回舱、转移级、登陆舱和返航卸货台另计。

## 数量和实际用途

**5 套发射设施与地面运载器。** LP-3／H-40 负责重型货运，LP-4／S-50 负责超重型任务。C-20 的载人、试飞、施工、补给、维修、油船和货运属于同一型号的任务模式。X-60 系列包括普通 UV 太空电梯和重型 UHV 太空电梯，见[电梯设计](34-heavy-space-elevator-design.md)。LP-0 至 LP-3 的表列 ID 为 Forge 主控。NeoForge 的 GT 加注台在对应 ID 前加 `gt_`。

| 发射台 | 运载器 | 当前生存入口和实际用途 | 生产判断 |
| --- | --- | --- | --- |
| LP-0 `proto_launch_pad` | P-01 | HV 试车架认证后组装。无人探空，回收飞行数据并分析，解锁 L-10 的制导前置。 | 可作为主线前置。专服曾用 GT 装配机制造套件并实飞，验证载具重启续飞。 |
| LP-1 `light_launch_pad` | L-10 | HV 无人入轨试飞。回收轨道数据可解锁 C-20 前置，也可搭载 120 kg 导航中继。 | 主线前置已有飞行回归。中继可部署、回传信号并在原发射台维护，不承运发货总线运单。 |
| LP-2 `medium_launch_pad` | C-20 | HV 主控和套件。有无人验证、载人、地球轨道货运和油船。两版另有 S-0 建造、补给和维修任务。Forge 以站体缺口分批装料，NeoForge 用站点核心部署。载人仍需真空试验与无人 C-20 入轨返航证明，允许飞行员额外邀请一位有目标站权限的乘客。 | 地球轨道物品货运有完整专服回归，可接入生产。载人地月和双客户端流程需单独验收。 |
| LP-3 `heavy_launch_pad` | H-40 | IV 无人重型箭，可提交地球轨道大宗货运。接收站使用 H1，地面下行使用重型回收坞。 | 已注册并有货运入口。两船争抢 H1、跨站撤权与 AE2 物品及流体应单独联测。 [重型货运](orbital-freighter.md) |
| LP-4 超重型发射场 `launch_complex` | S-50 | LuV 发射场支持组装、加注、无人地球轨道站物品补给及返场。载人地球往返走地面面板，入轨后可在 P3 接驳。两版可从现场面板或工作流提交 UHV 重型电梯建材任务。 | 两版常规补给使用 H1 签收。Forge 有历史载人往返及电梯施工证据。NeoForge 常规补给实飞与两版跨存档强停需分别验收。 |

[HV 注册](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvMachines.java#L22) · [超重型发射场注册](../forge/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/LaunchComplexRegistration.java#L32) · [研发目录](../common/src/main/java/cn/minerealms/ImmersiveAstra/core/progression/ProgressionCatalog.java#L20) · [HV 首航验证](27-hv-first-flight.md) · [超重型载人往返记录](archive/23-d0-provider-implementation.md)

## 已经形成的闭环

**HV 前置研发。** 实际 GT 试车 → P-01 探空回收和数据分析 → L-10 无人入轨、离轨和数据分析。历史专服验收投入测试提供的 GT 上游原料，由真实装配机生产两型套件，分析凭证来自实飞。该轮飞行和进度断言也通过。

**地球轨道物品货运。** 按库存缺口自动发单，地面 EV 成型机通过 GT 锡管向发货总线供料，第一趟 LP-2/C-20 在地球轨道站实卸 2 块耐压层板，轨道 IV 装配舱产出 4 块热控板，第二趟 C-20 将产品送至地面返航对接中心。专服验证了断电着陆后保货、供电后一次性卸货、实物入库、返回舱回收与收货信号，其他回归也覆盖了断点重启、取消、满仓返货和备用发射台选择。测试世界预置设施及部分物料，并加速飞行。早期示范用了预备套件。后续 Forge `c20refit` 用实际回收的返回舱完成 HV 翻修、重新装配和第二次实飞，两轮合计上行 4 件层压板、下行 4 件热控板。持续运营还要供给车辆套件、推进剂、电力和各道加工的消耗品。[货运操作](42-freight-dispatch.md) · [专服用例](../tools/server_fixtures/orbital_freight/README.md)

**S-0 施工和地月往返。** 2026-12-12 的 Forge 独立专服复跑，110 项游戏内检查与 43 项脚本检查全部通过。三趟 C-20 送齐材料，成型当时 844 单元的 S-0，另外一趟无人验证及一趟载人飞行。月轨重启比对的 28 个字段全部保留，同一站点完成登月、取样、回轨、返地、再入与回收。测试预置了资格中的 HV 前置、套件、材料和资源，使用 FakePlayer 并显式下船。已有真实客户端验收分别覆盖 LP-2 通行，以及从预置月轨出发的站体直连 12 项和 C-20 鼻端对接 14 项。两条月轨专服分段分别通过 29 和 30 项。 现行基础站材料见[空间站货单](40-modular-orbital-station.md)。历史地月整链日志与报告 `lunar-program-20261212-163441.json` · [LP-2 通行](33-lp2-elevator-integration.md) · 站体路线实测 `station-client-test.json` · C-20 路线实测 `carrier-client-test.json`

**L-10 导航中继。** 机主在主世界的待发 L-10 装入追溯指南针。真实入轨验证后部署中继，飞船 UUID 作为中继标识。中继每 1,200 刻回传一条信号，每 72,000 刻需维护。机主回原 LP-1 主控八格内，持红石执行 `/ia satellite service <飞船 UUID>`。工作流按飞船 UUID 查询 `deployed`，中继设备可读累计 `signals` 和 1,024 格的 `range`。维护到期后信号暂停累计，续期保留原计数。Forge 已验证断电回传、维护到期、红石续期及两次重启。中继登记在 Immersive Astra，遥测同时继续读取 GCYR 原有卫星。 [玩家操作](wiki/README.md#用-l-10-布设中继)

**S-50 常规物品补给。** 已成型的主世界 LP-4 由登记者控制。待发火箭需装物品和推进剂，目标需为有货运权限的地球轨道 S-0，签收时校验 H1 和货权。若无法签收，装载物随船返回。签收物品存入站点缓冲区，有本站货权的玩家在主控八格内执行 `/ia s50 collect`。领取以玩家存档中的入包标记结算，重启后由原领取者登录恢复事务。此路线承运物品，流体及总线自动出货继续走货运路线。Forge `s50supply` 已验证从成型发射台起飞、H1 授权、物品 NBT 和回收。 [玩家操作](wiki/README.md#用-s-50-给地球轨道站送物品)

## 仍影响正式投产的缺口

| 流程 | 当前缺口与开放范围 |
| --- | --- |
| **S-50 的等级与启用条件** | 两版均由 LuV GT 组装机制造，超重型发射场用时 1,000 tick，S-50 套件用时 1,800 tick。UHV 重型电梯目标另由 GT 的 `machines.highTierContent` 开启，发射场还要求 Assimp 拟合碰撞就绪。 [Forge 两项配方](../forge/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/AstraIndustryRecipes.java#L177) · [NeoForge 发射场](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/AstraIndustryRecipes.java#L196) · [NeoForge 套件](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/launch/LaunchSystems.java#L123) · [地面联锁](../forge/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/LaunchComplexMachine.java#L190) |
| **UHV 建材施工** | Forge 现有 S-50 重启用例从滑行段开始，分四次签收 128 块建材，检验余料、终端成型和历史回收。另有 `commissioningflight` 夹具从成型 GT 发射场起步，经组装、加注、发运和回收接通轨道终端。NeoForge 可选独立重型梯站，分批发运或在轨道主控补齐余量。共享回执单测覆盖写盘重读，NeoForge 从发射场到投运的整链仍需实飞。 [专服用例](../tools/server_fixtures/orbital_freight/README.md) · [电梯施工说明](34-heavy-space-elevator-design.md) |
| **普通 UV 电梯投运** | Forge 地面提交材料即可自动成型轨道终端。已有施工障碍修复、原址重建及 `elevatorcrew` 双乘员上下行、物品上行和流体返程记录。NeoForge 独立梯经施工通道搭建轨道端。两版仍需从生存配方起步，核对终端配对、首次有货收发和跨维预载。 [施工与重建](34-heavy-space-elevator-design.md#当前实现) · [设施覆盖](45-workflow-machine-coverage.md) |
| **载人资格回归** | Forge 已在开始和持续分析时检查资格，账本签发要求无人试飞。NeoForge 由 `CrewSystems` 记录真空试验和无人返航资格。两版都需复测仅有施工或货运记录时拒绝认证，符合条件的真实无人试飞后可通过。 [开始判定](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java#L441) · [分析中复核](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java#L549) · [账本签发规则](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvProgramData.java#L44) · [NeoForge 资格](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/crew/CrewSystems.java) |
| **S-0 建站尾船容量回归** | Forge 的活跃飞行计数已排除完工、已泊、在轨的施工船。单测至少 16 个站点完工且尾船保留后，第 17 次正常发射仍可进行。 [地面解除绑定](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java#L240) · [轨道停泊](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvRocketEntity.java#L535) · [全服名额判定](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvProgramData.java#L86) |
| **C-20 首次载人生存地月往返** | 本轮整链专服已跨过此前 `DEPLOY_LANDER` 阶段的测试供料空引用并完成地球回收。正式生存验收还要由普通玩家连续走完关键件制造、载人资格面板、真实舱口和重连、带样本回地分析。双真实客户端的驾驶员与乘客跨维度以及队伍隔离需要另验。 此前失败记录 `lunar-program-20261212-010419.json` · 当前整链通过记录 `lunar-program-20261212-163441.json` |
| **C-20 货运与跨天体航线** | C-20/H-40 仍负责同维地面与地球轨道短驳；跨天体自动路线使用已服役的 LuV `FREIGHTER`，由货运连接器绑定母站、地表仓口或轨道仓口，支持地面↔地面、地面↔轨道和轨道↔轨道的 月球、火星等天体间的航段。路线仍按真实端口、权限、泊位、能量、燃料、容量、签收和退款运行，不能靠 JSON 直接改库存。节点编辑器中的 GT 机台控制、AE2 合成 和实体管线交接见 [物流与自动化工厂](57-logistics-workflow-and-factory.md)。NeoForge 翻修复飞、两版多台 LP-2 并发周转以及真实 ME 库存与在途运单的联合故障恢复仍需验收。 [路线验证](../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L792) · [实体管线](49-pipe-automation-design.md) |
| **真实节点能控制的范围** | LP-0／LP-1 可运行无人地面动作，LP-2 组装卡在 Forge 指定站点安排无人试飞，NeoForge 指定站点时走货运组装。两版都有专用的建站、补给、维修组装卡，并提供 LP-2 故障和 ME 桥供电、频道读数。载人仍从现场发起。专用卡的撤权、阻塞、断电及重载需实机回归。LP-4 两版可组装、加注、发射、暂停和回收。可按飞船 UUID 查 `signed`、`landed` 和 `recovered`，常规补给以实际签收为准。 [节点覆盖](45-workflow-machine-coverage.md) |
| **专项航线** | 两版已接入 [C-20 无人油船、在轨加注和 S-50 载人接驳](flight-tanker-and-crew.md)。油船占 F1，载人 C-20 在 P1 或 P2 接油，S-50 载人使用 P3。多行星货运已经通过 `FREIGHTER` 路线入口接入；魔法推进为现有火箭的可选推进配置，亚尔夫海姆通过单独导航入口开放。 [S-50 出舱限制](../forge/src/main/java/cn/minerealms/ImmersiveAstra/rocket/RocketEntity.java) · [亚尔夫海姆入口](../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/AlfheimTravel.java) |

## 开放顺序和验收条件

1. **基础主线可开**。保留 HV 认证、LP-0／P-01、LP-1／L-10、LP-2／C-20 地球轨道站及物品货运。玩家领取的任务说明写清额外的加工和能源需求。加速专服的耗时只能用来判断状态正确，产能使用游戏正常速度实测。
2. **验收生存进度和多人容量，再验收地月主线**。复核分析前后资格和末班施工船容量。再用同一个普通玩家从真实 HV 配方和资格开始，建站、走电梯登舱、进站、出入登陆舱、采样、月轨重启、回地回收、用样本产出分析数据。核对材料消耗、乘员位置、凭证和任务 UUID。
3. **按任务验收 S-50。** 两版复测 LuV 常规补给。对真实 H1 货位执行正常签收、货权撤销及重启，检查未签收货物随船返回，再分别在领取保留、背包写盘和站仓结算阶段测试强停。UHV 施工按各版现有入口核对签收、续建、成型、动力井和首次车道运输。用同一批机壳对照两版四趟发运，重放旧货舱和已签收回执，确认机壳与施工进度均未重复增加。用相同动力井等级和视距比较跨维预载与行程耗时，见[乘车与调度](54-x60-elevator.md)。
4. **验收 H-40 货运支线**。按 H1 和重型回收坞的真实航线验证上行和下行。与 S-50 常规补给争抢最后一个 H1 时，核对签收与未交付余货。其余规划型号和未开放任务按各自状态说明。生产任务与科技树以已有入口和回执为准，避免用目录描述或已有模型提前发放解锁。

历史基线的 Gradle `check` 覆盖进度、HV 飞行、月球交会与电梯碰撞，另有 16 项 launch Python 检查通过。X-60 归类调整后的 `verifyProgression` 通过 140 项。运行报告和截图保存在本地验证目录，可通过仓库中的用例重跑。历史材料证据包括 C-20 实体生产线日志 `supplydemo.log` 和 S-50 分批续跑日志 `s50resume.log`。
