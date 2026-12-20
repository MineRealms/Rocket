# 节点编辑器机器覆盖审计

2026-12-11。本次核对 Rocket 自己注册的 GT 机器、功能方块和设备接口，另检查已接入的外部 GT、AE2 等模组。用普通和开启 GT 高阶内容的两份专服存档核对 Forge 方块注册表，再沿设备发现、卡片定义、执行入口逐项检查。普通组合记录 86 个 `immersiveastra` 方块，高阶组合 88 个。其中 GT 多方块主控分别为 40 和 42 个，差异是重型电梯的地面、轨道终端。以下注册 ID 省略共同的 `immersiveastra:` 前缀。状态是源码审计结论。

> 机器数量沿用 2026-12-11 基线。S-50 操作已按 2026-12-20 源码复核，现行型号和生产验收见[发射就绪报告](50-launch-production-readiness.md)。

## GT 多方块

基线中四种发射台可以按具体一台绑定卡片。高阶组合中有 **27 个 GT 主控没有对应设备能力**，另有 11 个通过站点、线路、运单或扩展解锁参与流程。这 27 个主控包括三个 HV 地面设施、十个 S-0 舱段、四种太空采矿机、四级电梯动力井和六个电梯工业舱。轨道装配舱已经能用总线跑货运闭环，工作流读取的是站点库存和运单，所以无法知道是哪台装配舱完成了加工，或者它因为什么停机。

| 机器注册 ID | 数量 | 现有接入 | 仍缺的机器能力 |
| --- | ---: | --- | --- |
| `proto_launch_pad`、`light_launch_pad` | 2 | 按发射台选择，支持无人组装、加注、发射、暂停、回收和飞行事件。LP-1 中继部署会产生实飞事件 `deployed`，卫星设备可读状态、`signals` 和 `range`。 | 追溯指南针载荷和维护由机主现场操作。可选魔法推进走专用面板。 |
| `medium_launch_pad` | 1 | 按发射台选择，有无人飞行卡片。货运由实际路线和运单驱动。 | S-0 建站、补给、维修及其货物操作没有独立卡片。 |
| `launch_complex` | 1 | 两版可选择 S-50 发射台，执行组装、加注、暂停和回收，或向有货权、具备 H1 的地球轨道 S-0 发射。通过同一飞船 UUID 追踪 `signed`、`landed` 和 `recovered`。Forge 还支持 UHV 电梯建材目标。 | 常规 S-50 发货只装物品，站点签收后由有货权的玩家在主控旁领取。NeoForge 的 UHV 电梯建材航线未接入。 |
| `hv_test_stand`、`hv_telemetry_station`、`hv_photovoltaic_station` | 3 | 试车架和 HV 遥测分析台会出现在遥测设施列表。光伏电站在自己的界面显示发电。三者都没有设施卡。 | 试车和分析的进度、结果、故障，光伏即时发电与库存。 |
| `return_dock` | 1 | 遥测列表显示成型状态。货运系统自动选站，节点通过运单知道是否签收。 | 无法选择或读取具体卸货站的占用、供电、卸货和阻塞状态。 |
| `telemetry_center`、`telemetry_core` | 2 | 工作流宿主，服务端检查成型、供电与权限。 | 其他流程无法用设施卡读取中心的故障原因、算力或研究数据状态。 |
| `workflow_flight`、`workflow_logistics`、`workflow_signals` | 3 | 成型、绑定并供电后按类型解锁操作卡。 | 扩展本身不可选择。流程无法分别读取三个扩展的在线、供电和故障状态。 |
| `s0_orbital_command_core` | 1 | 按整座 S-0 空间站选择。能读站点状态、氧气、能源、燃料、泊船数和授权货运端的库存。 | 主控与单独舱段状态、热量、散热、服务配电及扩建进度没有独立读数或动作。 |
| `station_hv_workshop`、`station_ev_workshop` | 2 | 向工坊及可运行的原生 GT 设备提供站内条件。产物接入货运总线后可进入流程。 | 无法选择工坊，或判断其中哪台机器正在工作、卡住或缺少条件。 |
| `station_iv_orbital_assembly`、`station_iv_orbital_smeltery`、`station_luv_orbital_materials`、`station_zpm_precision_assembly` | 4 | GT 本地配方执行，物品经仓口接入货运。 | 无法读取单台机的配方、进度、完成事件和停机原因，也没有启停动作。 |
| `station_iv_gravity_chamber`、`station_luv_vacuum_chamber`、`station_zpm_cleanroom`、`station_luv_gravity_control` | 4 | 本地运行，提供不同工艺环境或调节局部重力。 | 无法读取服务在线、环境有效性和负载。局部重力设置仍由现场模块操作。 |
| `space_elevator_ground_terminal`、`space_elevator_orbit_terminal`、`heavy_space_elevator_ground_terminal`、`heavy_space_elevator_orbit_terminal` | 4 | IV 起按整条电梯线路选择。可以读取施工进度、启用已配置的电梯货运路线。Forge 的重型线路还可作为 S-50 的建材目标。 | 无法分别选择两端或某一车道。界面能显示的停靠、方向、剩余时间，以及货梯可用运力，都没有可用的车道卡。 |
| `heavy_elevator_drive_mk_1`、`heavy_elevator_drive_mk_2`、`heavy_elevator_drive_mk_3`、`heavy_elevator_drive_mk_4` | 4 | 电梯内部检查动力井等级及可用电力。 | 无法选单座动力井，也不能读取成型、可用功率或当前线路运力。 |
| `elevator_orbital_assembler`、`elevator_orbital_extractor`、`elevator_orbital_miner`、`heavy_elevator_orbital_assembler`、`heavy_elevator_orbital_extractor`、`heavy_elevator_orbital_miner` | 6 | 普通与重型电梯的生产舱各自使用 GT 配方。 | 六个主控都没有自己的设备项、加工状态、产出事件或启停。 |
| `space_miner_ev`、`space_miner_iv`、`space_miner_luv`、`space_miner_zpm` | 4 | 本地按矿脉、能量、钻井液与 GT 仓口运行。用螺丝刀在停机时切换采矿和抽液。 | 四级都没有设备项。流程读不到矿种、剩余储量、当前模式、仓口缺料或矿脉耗尽，也不能请求切换模式。 |

关键调用在 [WorkflowEnvironment](../forge/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java)、[WorkflowNodes](../common/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowNodes.java) 和 [TelemetryAssets](../forge/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetryAssets.java)。其中 `TelemetryAssets.trackable()` 决定哪些 GT 方块会登记，`WorkflowEnvironment` 还会从登记结果中筛选。任务设施绑定器只接扩展和任务信号端口。[WorkflowLinker](../forge/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowLinker.java)

S-50 的常规补给工作流由发射台所有者提交，签收再次检查站点货权和 H1 状态。建议将 `signed` 和 `landed` 的等待超时各设为 24,000 刻，再回收飞船。签收表明物品已归入站点缓冲区。领取操作由有货权的玩家到站执行 `/ia s50 collect`。 [L-10 与 S-50 玩家步骤](wiki/README.md#用-l-10-布设中继)

## 功能方块、仓口与附属设备

| 设备注册 ID | 现有接入和缺口 |
| --- | --- |
| `workflow_signal_port` | 有独立输入、输出和信号触发卡。可通过普通红石接入外围设备。跨维度信号需 LuV 中心。 |
| `freight_dispatch_bus`、`freight_receiving_bus` | 通过航线和站点接入。能调航线目标、指定发射台、发固定运单、等待签收。没有独立地面端口库存、缓冲可用量或收发口读卡。当前库存卡只查指定轨道站内、符合距离和权限的货运端口及其 ME 库存。 |
| `freight_console`、`freight_signal_processor`、`freight_signal_relay`、`freight_red_signal_wire`、`freight_green_signal_wire` | 调度终端和红绿信号各用自己的设置及传输。节点可经过普通红石与它们衔接。目前没有读取私有红绿网络原始信号、频道或具体处理器的卡。 |
| `freight_me_bridge` | 安装 AE2 时接入。节点通过航线和站点可利用连上的 ME 物品、流体库存，设备本身没有在线、频道、电力和容量卡。 |
| `airlock_controller`、`airlock_frame`、`airlock_panel`、`s0_pressure_bulkhead` | 气闸和舱壁隔断各自实现气密状态及现场操作。没有气闸压差、锁定、门状态和循环请求卡。 |
| `gravity_adjustment_module`、`station_power_coupler`、`station_radiator` | 重力调整为现场操作。配电与散热是站点系统统计的硬件。节点没有重力范围、可用配电、实际散热和热告警卡。 |
| `orbital_observatory`、`orbital_essentia_lab` | 星辉观测仪和源质实验台使用各自的可选模组及现场交互。没有科研任务、输出、条件或故障卡。 |
| `station_light_panel`、`station_light_industrial`、`station_light_deck`、`station_light_strip_2`、`station_light_strip_3`、`station_light_strip_4` | 六类灯具用调光器和本地供电。节点无法读取供电与亮灯状态，或切换一组灯具的预设。 |
| `elevator_cabin_panel` | 服务现场乘客操作。节点侧的电梯货运由线路和运单驱动，没有对应的面板目标。 |
| `telemetry_desk`、`telemetry_wall_display`、`telemetry_frame`、`telemetry_panel` | 控制台和大屏用现场交互、Pad 或指示器操作。工作流没有可发布到指定屏幕的任务焦点或告警卡。 |
| `telemetry_local_computer`、`telemetry_processor_iv`、`telemetry_processor_luv`、`telemetry_processor_zpm`、`telemetry_processor_uv`、`telemetry_processor_uhv`、`telemetry_rack`、`telemetry_shell`、`telemetry_glass`、`telemetry_light`、`hv_photovoltaic_panel` | 主控的计算、等级、形状或外观部件。相关工作流信息适合由所属主控提供，比如合计计算能力、机柜与光伏阵列状态。 |
| `s0_casing`、`s0_floor`、`s0_window`、`example_block`、`starlight_propellant`、`thaumic_propellant` | 结构件、示例块和燃料流体方块。与设备相关的读数可从结构主控或燃料仓获取。 |

外部 GT 的物品、流体和能源仓可作为本地机器接口。S-0 和电梯还可通过已有仓口中继配对传输。外部 GT、GTCA、GTNN、Pollution 和 AE2 的整机没有任务编辑器绑定入口。标准红石可通过任务信号端口衔接，具体能力取决于机器、覆盖板或总线。当前 AE2 路径提供库存及物料搬运，AE2 自动合成任务的提交、剩余量和合成完成事件没有现成节点。 [仓口中继](../forge/src/main/java/cn/minerealms/ImmersiveAstra/station/StationHatchRelay.java) · [货运库存](../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java) · [AE2 接口](../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightAe2.java)

设备接口和接线原则见[节点与物流](#节点与物流)。运行示例见[轨道工厂](48-factory-showcase.md)。

## 对实际产线的影响

1. **采矿 → 加工 → 运回地面**目前只能用库存是否变动来推断生产。接入太空采矿机、S-0 工业舱和电梯生产舱后，节点可以区分缺电、缺料、出仓堵塞、矿脉枯竭和环境不足，并按真实产出发运单。
2. **发运 → 对接 → 卸货**目前能追踪运单。独立接入返航卸货站、电梯车道和动力井后，可以在发单前检查是否有落点、卸货电力或可用货梯，并把相应故障送到遥测屏幕。
3. **开机、停机、换模式**需要服务端按设备校验权限与运行条件。采矿机已有停机后换模式的限制，气闸已有锁和气密检查，遥测研究已有原研究配方门槛。节点动作应通过这些现有入口。开放明确绑定的 GT 设备后，读取和普通启停可以复用，选配方、发射、电梯车道和气闸循环仍按各自设施处理。

## 节点与物流

下面的表列出设计时的节点职责，实际可用动作以上面的设备覆盖表为准。绑定记录包含持久 ID、维度、位置、设备定义和授权。服务端执行动作前要复查设备身份，避免同址替换后沿用旧授权。


| 节点 | 玩家操作 | 可复用范围 |
| --- | --- | --- |
| 读取设备 | 选择要看的状态，比如成型、供电、配方、进度、故障原因 | 已绑定的 GT、Rocket 工业舱、矿机及基础设施，字段随设备能力出现 |
| 读取仓口 | 选择具体输入仓、输出仓或缓冲箱，再选物品、流体或标签 | GT 仓口、Rocket 货运端口和普通可绑定存储。保留真实物品与流体类型 |
| 当设备或库存变化 | 选择完成、入仓、故障、恢复或阈值越线，输出设备、批次或数量 | 符合事件能力的设备。离线或读数过期用单独状态表示 |
| 设备操作 | 选择开放接单、停接新批次或恢复。矿机、电梯等设备出现自己的操作项 | 所有操作有明确的前置条件与权限。可以接到失败输出 |
| 搬运物料 | 从指定供给端把实物送到指定请求端，等待搬运回执 | 本地使用明确配对、有限容量和吞吐的端口。跨维度走 C-20 或电梯 |
| 等待任务 | 用运单、飞船或设备任务 ID 匹配事件 | 接单、完成与实际签收分别使用对应回执 |

同一工厂内用 [GT 管线](49-pipe-automation-design.md) 接仓口。跨站请求使用[货运单](42-freight-dispatch.md)，等待实际签收再触发下一批。不能用轨道端提货或库存变化代替地面卸货凭证。模板导入后重新绑定设施，不继承原世界的授权。故障恢复与重启验证见[专服工具](../tools/server_fixtures/orbital_freight/README.md)。
