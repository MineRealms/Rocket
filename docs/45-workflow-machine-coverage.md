# 节点编辑器机器覆盖审计

2026-12-11。本次核对 Rocket 自己注册的 GT 机器、功能方块和设备接口，另检查已接入的外部 GT、AE2 等模组。用普通和开启 GT 高阶内容的两份专服存档核对 Forge 方块注册表，再沿设备发现、卡片定义、执行入口逐项检查。普通组合记录 86 个 `immersiveastra` 方块，高阶组合 88 个。其中 GT 多方块主控分别为 40 和 42 个，差异是重型电梯的地面、轨道终端。以下注册 ID 省略共同的 `immersiveastra:` 前缀。状态是源码审计结论。

> 机器数量沿用 2026-12-11 的 Forge 基线。下表以 `9117cb1c` 为基线，LP-2、S-50 和 ME 桥按当前 Forge 1.20.1 与 NeoForge 1.21.1 源码更新。型号与生产验收见[发射就绪报告](50-launch-production-readiness.md)。

## GT 多方块

本页按工作流入口分组。当前两版 GT 主控总数和面板差异见[大型机器清单](audit/gt-facilities.md)，下文的 42 是旧版统计范围。

旧表将 42 个主控分为 4 个发射台、11 个间接接入设备和 27 个无专用卡片的主控。按现有绑定入口复核，原来的 27 个都能走通用 GT 机台绑定。其中 **14 个**可用加工机的状态、进度和启停接口（4 个 S-0 加工舱、6 个电梯工业舱、4 个原有矿机），**13 个**是设施控制器（3 个 HV 设施、6 个 S-0 工坊与服务舱、4 个动力井）。控制器的 `online` 只表示可访问，不能据此判断是否成型、通电或具备服务能力。这个分组是源码核对结果，逐机实测仍需按下文条件复核。

| 机器注册 ID | 数量 | 现有接入 | 专用操作与读数边界 |
| --- | ---: | --- | --- |
| `proto_launch_pad`、`light_launch_pad` | 2 | 支持无人组装、加注、发射、暂停、回收和飞行事件。LP-1 中继部署会产生实飞事件 `deployed`，卫星设备可读状态、`signals` 和 `range`。 | 追溯指南针载荷和维护由机主现场操作。可选魔法推进走专用面板。 |
| `medium_launch_pad` | 1 | LP-2 可选发射台。Forge 的组装卡要求指定站点并安排无人试飞。NeoForge 指定站点时走货运组装。两版都能通过航线发货。 | 建站、补给、维修各有专用组装卡，另有发射台诊断卡。载人任务仍需现场操作。油船发运及在轨加注见[接驳指南](flight-tanker-and-crew.md)。 |
| `heavy_launch_pad` | 1 | LP-3 用于 H-40 货运，按航线指定承运发射台。 | Forge 拒绝直接用组装卡调度 LP-3。此项在旧统计之外。 |
| `launch_complex` | 1 | 两版可选择 S-50 发射台，执行组装、加注、暂停和回收，或向有货权、具备 H1 的地球轨道 S-0 发射。通过同一飞船 UUID 追踪 `signed`、`landed` 和 `recovered`。两版均支持 UHV 电梯建材目标。 | 常规 S-50 发货只装物品，站点签收后由有货权的玩家在主控旁领取。NeoForge 的建材目标限站主名下的独立重型梯站。 |
| `hv_test_stand`、`hv_telemetry_station`、`hv_photovoltaic_station` | 3 | 可作为通用机台绑定。Forge 遥测列表另有试车架和分析台，NeoForge 的光伏电站属于遥测登记设备。 | 试车、分析结果、故障和光伏发电量仍看设施面板。 |
| `return_dock` | 1 | 遥测列表显示成型状态。货运系统自动选站，节点通过运单知道是否签收。 | 可绑定主控，具体站点的占用、供电、卸货及阻塞状态没有专用读数。 |
| `telemetry_center`、`telemetry_core` | 2 | 工作流宿主，服务端检查成型、供电与权限。 | 其他流程无法用设施卡读取中心的故障原因、算力或研究数据状态。 |
| `workflow_flight`、`workflow_logistics`、`workflow_signals` | 3 | 成型、绑定并供电后按类型解锁操作卡。机台、AE2 合成和总线库存卡需要物流扩展。 | 扩展本身不可选择。流程无法分别读取三个扩展的在线、供电和故障状态。 |
| `s0_orbital_command_core` | 1 | 站点可读状态、氧气、能源、燃料、授权库存和 `docked`。Forge 返回泊船数，NeoForge 返回是否有船。施工单可读 `yard_active`、`yard_done`、`yard_total` 和 `yard_missing`。 | 施工读数按整站当前工单统计。热量、散热和服务配电仍需现场查看。 |
| `station_hv_workshop`、`station_ev_workshop` | 2 | 向工坊及可运行的原生 GT 设备提供站内条件。产物接入货运总线后可进入流程。 | 可绑定工坊主控。工坊中的机器须分别绑定，才能读取各自状态和进度。 |
| `station_iv_orbital_assembly`、`station_iv_orbital_smeltery`、`station_luv_orbital_materials`、`station_zpm_precision_assembly` | 4 | GT 本地配方执行，物品经仓口接入货运。 | 每台可读状态和进度、执行启停。具体配方、批次完成事件和停机原因仍需另查。 |
| `station_iv_gravity_chamber`、`station_luv_vacuum_chamber`、`station_zpm_cleanroom`、`station_luv_gravity_control` | 4 | 本地运行，提供不同工艺环境或调节局部重力。 | 可绑定主控，服务在线、环境有效性和负载没有专用指标。局部重力设置仍由现场模块操作。 |
| `space_elevator_ground_terminal`、`space_elevator_orbit_terminal`、`heavy_space_elevator_ground_terminal`、`heavy_space_elevator_orbit_terminal` | 4 | IV 起按整条电梯线路选择。可以读取施工进度、启用已配置的电梯货运路线。两版均可把符合条件的重型线路选作 S-50 建材目标。 | 可单独绑定两端主控。界面能显示的停靠、方向、剩余时间，以及货梯可用运力，都没有可用的车道卡。NeoForge 独立梯的线路入口按梯站查询施工进度。 |
| `heavy_elevator_drive_mk_1`、`heavy_elevator_drive_mk_2`、`heavy_elevator_drive_mk_3`、`heavy_elevator_drive_mk_4` | 4 | 电梯内部检查动力井等级及可用电力。 | 可绑定单座动力井。成型、可用功率和线路运力仍需看调度面板。 |
| `elevator_orbital_assembler`、`elevator_orbital_extractor`、`elevator_orbital_miner`、`heavy_elevator_orbital_assembler`、`heavy_elevator_orbital_extractor`、`heavy_elevator_orbital_miner` | 6 | 普通与重型电梯的生产舱各自使用 GT 配方。 | 六个主控均可按机台读取状态、进度和执行启停。没有独立的产出事件。 |
| `space_miner_ev`、`space_miner_iv`、`space_miner_luv`、`space_miner_zpm` | 4 | 本地按矿脉、能量、钻井液与 GT 仓口运行。用螺丝刀在停机时切换采矿和抽液。 | 可按机台读取状态、进度和执行启停。矿种、剩余储量、当前模式、仓口缺料和矿脉耗尽没有专用读数。换模式仍需现场操作。 |

LP-0 至 LP-3 在 Forge 直接使用表列主控，NeoForge 选择带 `gt_` 前缀的 GT 发射台。

NeoForge 的十种 S-0 舱段主控在表列 ID 后加 `_controller`，原 ID 为套件。两版另有 `space_miner_uv`，沿用同一套机台接口，未计入旧表。 [舱段注册](../common/src/main/java/cn/minerealms/ImmersiveAstra/station/StationBayId.java) · [采矿机等级](../forge/src/main/java/cn/minerealms/ImmersiveAstra/mining/MiningRig.java)

两版均先用工作流链接器选择自己的遥测中心，再右击有权访问的 GT 机台。遥测中心用于选择工作流宿主，扩展和受控仓口有独立绑定入口。`TelemetryAssets.trackable()` 负责遥测登记，通用机台由 `WorkflowStore.bindMachine()` 单独保存。区块加载、玩家权限和端点有效性决定机台是否出现在选择列表。 [Forge 链接器](../forge/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowLinker.java) · [NeoForge 链接器](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowLinker.java) · [Forge 执行入口](../forge/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java) · [NeoForge 执行入口](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java) · [节点定义](../common/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowNodes.java) · [遥测登记](../forge/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetryAssets.java)

S-50 的常规补给工作流由发射台所有者提交，签收再次检查站点货权和 H1 状态。建议将 `signed` 和 `landed` 的等待超时各设为 24,000 刻，再回收飞船。签收表明物品已归入站点缓冲区。领取操作由有货权的玩家到站执行 `/ia s50 collect`。 [L-10 与 S-50 玩家步骤](wiki/README.md#用-l-10-布设中继)

### LP-2 与 LP-4 的专用任务

| 任务 | 如何选择目标 | 如何接下一步 |
| --- | --- | --- |
| LP-2 建站 `lp2_construct` | 只选发射台。Forge 优先续建同一星体上可用的预留站，无可用站时申请新站。NeoForge 使用一枚站点核心部署地球轨道站。 | 成功输出飞船编号 `flight`。同一发射台接「加注」，等就绪后接「发射」，沿用已组装的任务。 |
| LP-2 补给 `lp2_supply`、维修 `lp2_repair` | 选择发射台和地球轨道 S-0。补给需货权，维修另需建造权。 | 同上。另备[服务物料](flight-tanker-and-crew.md#c-20-建站补给与维修)。失败分支先查设备和站权。 |
| LP-4 电梯建材 | 使用「发射」卡 `launch`，选择已登记的 S-50 发射场和站主自己的 UHV 电梯。 | `signed` 代表该船已向梯站交付机壳。每趟最多 32 块，累计 128 块后开工。[施工与余料](34-heavy-space-elevator-design.md#签收与续建) |

「LP-2 发射台诊断」`lp2_status` 读取主控状态 `value`、当前任务 `purpose`、能源仓 `energy`（EU）、燃料和液氧输入仓 `fuel`、`oxygen`（mB）。未成型时只报告 `unformed`。成型后可报告接口缺失 `offline`、断电 `unpowered`、接口停用或净空受阻 `blocked`，其余情况沿用发射台状态。没有待查的船时，任务读数缺失。读不到受权设备时不返回库存数值。下游流程应单独处理缺读数超时和实际为零两种情况。

## 功能方块、仓口与附属设备

| 设备注册 ID | 现有接入和缺口 |
| --- | --- |
| `workflow_signal_port` | 有独立输入、输出和信号触发卡。可通过普通红石接入外围设备。跨维度信号需 LuV 中心。 |
| `freight_dispatch_bus`、`freight_receiving_bus` | 通过航线和站点接入。能调航线目标、指定发射台、发固定运单、等待签收。已绑定的总线可单独查询物品库存。站点库存卡按站点、距离和权限查询货运端口及其 ME 库存。 |
| `freight_console`、`freight_signal_processor`、`freight_signal_relay` | 货运设备使用绝缘信号线卷和陶瓷有线中继。按总线 → 处理器 → 收货总线的方向逐段接线。节点也可通过普通红石衔接。 |
| `freight_me_bridge` | 安装 AE2 时接入。航线和站点可利用相连的 ME 物品、流体库存。节点通过相邻总线提交、等待或查询合成。「ME 桥供电与频道」卡可查连接状态，容量仍无专用读数。 |
| `airlock_controller`、`airlock_frame`、`airlock_panel`、`s0_pressure_bulkhead` | 气闸和舱壁隔断各自实现气密状态及现场操作。没有气闸压差、锁定、门状态和循环请求卡。 |
| `gravity_adjustment_module`、`station_power_coupler`、`station_radiator` | 重力调整为现场操作。配电与散热是站点系统统计的硬件。节点没有重力范围、可用配电、实际散热和热告警卡。 |
| `orbital_observatory`、`orbital_essentia_lab` | 星辉观测仪和源质实验台使用各自的可选模组及现场交互。没有科研任务、输出、条件或故障卡。 |
| `station_light_panel`、`station_light_industrial`、`station_light_deck`、`station_light_strip_2`、`station_light_strip_3`、`station_light_strip_4` | 六类灯具用调光器和本地供电。节点无法读取供电与亮灯状态，或切换一组灯具的预设。 |
| `elevator_cabin_panel` | 服务现场乘客操作。节点侧的电梯货运由线路和运单驱动，没有对应的面板目标。 |
| `telemetry_desk`、`telemetry_wall_display`、`telemetry_frame`、`telemetry_panel` | 控制台和大屏用现场交互、Pad 或指示器操作。工作流没有可发布到指定屏幕的任务焦点或告警卡。 |
| `telemetry_local_computer`、`telemetry_processor_iv`、`telemetry_processor_luv`、`telemetry_processor_zpm`、`telemetry_processor_uv`、`telemetry_processor_uhv`、`telemetry_rack`、`telemetry_shell`、`telemetry_glass`、`telemetry_light`、`hv_photovoltaic_panel` | 主控的计算、等级、形状或外观部件。相关工作流信息适合由所属主控提供，比如合计计算能力、机柜与光伏阵列状态。 |
| `s0_casing`、`s0_floor`、`s0_window`、`example_block`、`starlight_propellant`、`thaumic_propellant` | 结构件、示例块和燃料流体方块。与设备相关的读数可从结构主控或燃料仓获取。 |

外部 GT、GTCA、GTNN 和 Pollution 的 GT 机台也可按通用接口绑定。物品、流体和能源仓可作本地接口，S-0 和电梯可通过仓口中继配对传输。AE2 用货运总线与 ME 桥接入，`ae2_craft`、`ae2_craft_wait`、`ae2_craft_status` 分别提交、等待和查询合成。在「工厂」中选择 `me_bridge`，绑定同一遥测中心下自己有权访问的货运总线。`power`、`channel`、`active` 用 1 和 0 分别表示有无供电、频道是否满足、节点是否激活。`value` 依次区分 `unpowered`、`no_channel`、`online` 和 `offline`。频道读数只表示需求是否得到满足。桥被拆除、端点卸载或权限撤销时，读数缺失。数字白板保持只读。 [仓口中继](../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationHatchRelay.java) · [货运库存](../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java) · [AE2 接口](../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightAe2.java)

设备接口和接线原则见[节点与物流](#节点与物流)。运行示例见[轨道工厂](48-factory-showcase.md)。

## 对实际产线的影响

1. **采矿 → 加工 → 运回地面**　用机台进度和工作状态观察加工，再看出口实物库存决定发单。`waiting` 无法区分缺电、缺料、出仓堵塞、矿脉枯竭和环境不足。物品管端面可计量，中间管段的逐段流量见[信号与管线](49-pipe-automation-design.md)。
2. **发运 → 对接 → 卸货**　用运单追踪签收。返航卸货站、电梯车道和动力井的专用状态仍需到现场复核。
3. **开机、停机、换模式**　`machine_control` 只调用 `IControllable` 的工作开关。采矿机换模式、气闸循环和发射仍按各自设施的条件执行。双端逐台验证时，记录可选设备、读数及动作结果，再断线、撤权、堵塞输出或替换同址主控，核对失效读数和失败分支。

## 节点与物流

下表列出设计时的节点职责，实际可用动作以上面的设备覆盖表为准。通用机台按端点 ID、维度、位置和方块类型检查绑定。同址同型替换后的身份与授权需单独验证。


| 节点 | 玩家操作 | 可复用范围 |
| --- | --- | --- |
| 读取设备 | 读取状态、物品库存和加工进度 | `machine_status` 读取状态，`machine_stock` 要求物品接口，`machine_progress` 要求 `IWorkable` |
| 读取仓口 | 选择具体输入仓、输出仓或缓冲箱，再选物品、流体或标签 | GT 仓口、Rocket 货运端口和普通可绑定存储。保留真实物品与流体类型 |
| 当设备或库存变化 | 选择完成、入仓、故障、恢复或阈值越线，输出设备、批次或数量 | 符合事件能力的设备。离线或读数过期用单独状态表示 |
| 设备操作 | 开关机台的工作许可 | `machine_control` 只对有权限的 `IControllable` 机台生效，失败可接分支 |
| 搬运物料 | 从指定供给端把实物送到指定请求端，等待搬运回执 | `cargo_handoff` 需要同维度的连续 GT 物品管或流体管。跨维度走货运路线 |
| 等待任务 | 用运单、飞船或设备任务 ID 匹配事件 | 接单、完成与实际签收分别使用对应回执 |

同一工厂内用 [GT 管线](49-pipe-automation-design.md) 接仓口。跨站请求使用[货运单](42-freight-dispatch.md)，等待实际签收再触发下一批。不能用轨道端提货或库存变化代替地面卸货凭证。模板导入后重新绑定设施，不继承原世界的授权。故障恢复与重启验证见[专服工具](../tools/server_fixtures/orbital_freight/README.md)。
