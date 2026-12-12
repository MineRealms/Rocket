# ROCKET / Immersive Astra

统一开发分支为 `main`。Forge 1.20.1 是功能基线，NeoForge 1.21.1 仍在移植。两个版本分别生成 Immersive Astra、Astra Civilization 和 Astra Thief 三个模组。参见[构建说明](multiversion/README.md)与[核心玩法联测](docs/audit/1.21/17-logistics.md)。

Minecraft 1.20.1 / Forge 47.4.29 的航天与工业 Mod。玩家用 GTCEu 生产火箭和舱段，将搭在实际方块上的地面设施、轨道站与轨道工厂连成运输网络。GCYR 提供已经用于实测的地球轨道与月球维度。

主世界的伙计、村庄与边境研究所由独立的 Astra 文明模组提供，见[安装与玩家说明书](docs/bandfolk/README.md)。沉浸式火箭负责航天与行星系统，也保留依赖行星设备的月球与火星遗址，见[十处文明遗址](docs/39-lunar-and-martian-sites.md)。

Development runtime bundle: [setup, pinned mods and verification](docs/38-development-runtime-bundle.md).

## 快速开始

开发客户端从仓库根目录运行 `Start-Minecraft.bat`。在 [Forge 工程](forge-1.20.1-47.4.29-mdk/) 内，也可以按下列命令启动客户端、启动专服或构建。初次启动会准备 Gradle、Minecraft 和 Java 工具链。游戏使用 Java 17，开发依赖及其固定版本见 [运行环境](docs/38-development-runtime-bundle.md)。

```powershell
.\run-client.bat
.\run-server.bat
.\build-mod.bat
```

构建完成后，可部署的 Mod 位于 `forge-1.20.1-47.4.29-mdk/build/libs/immersiveastra-1.0.0.jar`。源码以外的固定依赖可查 [模组清单](forge-1.20.1-47.4.29-mdk/libs/bundle.json)。

GT 多方块按结构预览搭建。从 HV 起可以铺设普通货运航线，EV 起可以把航线接入遥测和节点工作流，IV 起可以在轨道建设工业加工链。AssimpLoader 提供设施模型，AE2 可接入货运库存，JEI 可向节点拖入物品与流体。各档配方、运行依赖和可选集成入口见 [LV–UHV 航天制造](docs/39-lv-uhv-manufacturing.md)。

## 玩法进度

| 阶段 | 可以做什么 | 看哪里 |
| --- | --- | --- |
| LV–MV | 预制基础材料和零件，准备 HV 航天产线。 | [航天制造](docs/39-lv-uhv-manufacturing.md) |
| HV 后期 | 由 P-01 探空和 L-10 无人入轨取得前置数据，再用 LP-2、C-20 部署地球轨道 S-0。主服务舱接六向节点，可扩建工坊。普通 C-20 固定航线可按库存自动补货。 | [HV 首航](docs/27-hv-first-flight.md) · [航线](docs/42-freight-dispatch.md) · [S-0 空间站](docs/40-modular-orbital-station.md) |
| EV | 建造遥测中心和扩展模块，用 Pad 查任务；也可组装独立屏幕和远程指示器。工作流可读取设施状态、发货和记录回执。EV 工坊沿用 HV 工坊的主体。 | [遥测与工作流](docs/43-telemetry-workflows.md) |
| IV | 接上可穿行的轨道组装舱、轨道冶炼工厂和工艺重力舱，制作热控板、承力环等。红绿信号线可以联动货运端口、AE2 与普通红石。 | [模块化空间站](docs/40-modular-orbital-station.md) · [货运信号](docs/42-freight-dispatch.md#me遥测中心和信号) |
| LuV–UHV | LuV 可扩建真空、材料和可调重力舱，ZPM 扩建洁净与精密组装舱。遥测中心从 LuV 引入算力和研究数据，后续级别逐步提高要求。 | [站体扩建](docs/40-modular-orbital-station.md#舱室进度与生产分工) · [遥测等级](art/telemetry_center/README.md) |

空间站主体是实际方块，工坊和大型功能舱预留中央通道。站主可授予访客、船员、工程、货运角色，装有 FTB Teams 时可主动开启队伍共享。工业灯具可接站体供电，持调光器用左右键框选后设定颜色。[空间站权限与照明](docs/40-modular-orbital-station.md)

## 从地面生产到轨道加工，再把成品运回

1. **搭设施。** 在地面建 EV 成型压机、LP-2、返航对接中心和遥测中心；在轨道部署 S-0，接上已供电的 IV 轨道组装舱。给遥测中心绑定飞行控制与轨道物流扩展，给 LP-2 提供 C-20 套件、燃料、液氧和 EU。
2. **接两条航线。** 用货运航线卡依次点发货总线、LP-2 主控、收货总线。上行把地面压机接到轨道组装舱，下行把轨道成品发货总线接到地面返航对接中心的收货总线。两条航线可保持自动补货关闭，由节点提交固定批量的运单。
3. **跑生产。** 地面压机用 2 个贮箱壁板、4 块钛板、2 块 PTFE 板产出 4 块承压壳体层压板。第一艘 C-20 送其中 2 块上行。轨道组装舱再消耗 4 块铜板和 4 块铝板，加工成 4 块轨道热控板。第二艘 C-20 升空接货并返航。
4. **收货与回收。** 返航对接中心是 9×9 GT 结构，收货总线在控制器后 1 格，着陆中心在后 5 格。每次卸货需 8,192 EU。卸货条件不足时，货物留在舱内等待。LP-2 回收的返回舱可在 HV 装配机翻修，用于下一套 C-20。

### 用节点自动发单

```text
手动触发
  → 发出货运单（上行，2 件）→ 等待这笔运单完成
  → 等待条件（空间站热控板库存至少 4）
  → 发出货运单（下行，4 件）→ 等待这笔运单完成 → 记录结果
```

- 每个「发出货运单」的运单编号接到对应「等待货运单」。该节点可在收货后继续，也可等待卸货与回收结单。将失败和超时接入日志分支。
- 用「物品／流体选择器 → 查询站点库存 → 数值比较」驱动「等待条件」。在等待节点选中空间站，节点运行时会续租对应区块。
- 右键遥测主控进入工作流。左侧拖出节点，中间连线，单击卡片在右侧调整设置。点击物品／流体槽可从玩家背包取样或搜索全局目录；JEI 可将材料拖到设置槽，或拖到选择面板右上角的槽。流体以 mB 计量。
- 用「预演」检查连线和能力，「保存」存草稿，「发布」启用流程，「运行」触发已发布的手动入口。模板以 JSON 交换，导入后按当前世界重绑定航线和空间站。缺失的节点和设施可在灰卡上查看并重新编辑。

详细建造、权限和操作顺序见 [工作流教程](docs/43-telemetry-workflows.md#地面制造轨道加工返航卸货)。手持巡检器可在世界中查看已绑定设施和线路。旧工厂图里的「移交物料」需迁移到 GT 实体管线。[受控仓、公开交接与信号巡检](docs/47-automation-cargo-custody.md) · [AE2 标签接口、红绿信号与电梯货运](docs/42-freight-dispatch.md) · [三工作流演示与坐标](docs/48-factory-showcase.md)

## GT 实体管线与信号网络

EV 的遥测中心与信号交换站能通过绝缘线卷和陶瓷中继连接 GT 管线检测、执行覆盖板。每段线最多 24 格，渲染为悬链线。IV 主控新增同维度 64 格无线信号，IV 无线中继可续传。有线和无线均使用明确绑定的设备。

节点可以读取端面、管内流体、电缆负载与管口实际计量，也可以开关 GT 端面和切换出口。物资与 EU 由 GT 管网输送，跨维度货物由飞船或太空电梯运输。旧「移交物料」卡保留在导入图中并标记需要改线。[搭建、权限与旧存档迁移](docs/49-pipe-automation-design.md)

## 关联设施

- **遥测中心**有大厅和分体核心两种形式，追踪玩家登记的发射台、航天器、卫星、地面站等设施。启用可选的 FTB Teams 共享后可纳入同队设施。一个中心最多绑定两块独立屏幕，可切换任务并查看执行阶段。自动发射、调度和信号控制各自由已成型且供电的扩展提供。[设施绑定、屏幕控制与升级](docs/43-telemetry-workflows.md)
- **太空电梯**从地面委托轨道施工。普通 UV 电梯由站主提交结构材料，重型 UHV 电梯用 S-50 分批运送建材，可在发射台面板或工作流发射。料齐后服务端组装轨道 GT 终端。地面主控显示签收量、施工进度及障碍坐标。[当前实现与设计](docs/34-heavy-space-elevator-design.md#当前实现)
- **月面地形**在新的 GCYR 月面区块中使用下凹的撞击坑和低坑缘。对应的世界生成入口在 [LunarCraterFeature](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/gcyr/worldgen/LunarCraterFeature.java)。
- **轨道工艺与可选实验**包括 IV 冶炼与工艺重力、LuV 局部重力和真空加工、ZPM 洁净精密组装。装有 Astral Sorcery 或 Thaumcraft 时，EV 工坊可开启对应的星辉观测或源质实验。[配方与舱段](docs/40-modular-orbital-station.md)

## 给维护者和 Agent

源码位于 [ImmersiveAstra](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/)。

| 改哪里 | 主要入口 |
| --- | --- |
| 编辑器、选择器、JEI 拖放 | [client/workflow](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/client/workflow/) |
| 卡片、连线、运行队列与发布权限 | [WorkflowNodes、WorkflowGraph、WorkflowProgram、WorkflowStore、WorkflowNetwork](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/) |
| 一次性运单、库存补货、签收及重启恢复 | [FreightData](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java) · [货运端口与 AE2](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/) |
| C-20 返航交接、GT 对接平台、返回舱翻修 | [HvRocketEntity](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvRocketEntity.java) · [ReturnDock](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/ReturnDock.java) · [Blender 导出脚本](art/return_dock/build_deck.py) |
| 遥测设施登记、中心升级和大屏 | [telemetry](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/) · [模型和算力表](art/telemetry_center/README.md) |
| 空间站部署、区块保持与电梯施工 | [StationService](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/station/StationService.java) · [HeavyElevatorConstruction](forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/HeavyElevatorConstruction.java) |

## 技术文档索引

| 文档 | 内容 |
| --- | --- |
| [玩家空间站与静态地月航行](docs/29-player-stations-and-static-lunar-travel.md) | 最新：无人先建站、发射选站、多站隔离、固定坐标母站地月航行与登陆舱 |
| [HV 无人首航实施与操作](docs/27-hv-first-flight.md) | 地面认证、真实 GT 制造、P-01 探空、L-10 入轨返回、光伏、模型和专服验证 |
| [HV 基础与天体服务实施记录](docs/26-hv-foundations-implementation.md) | P-01/LP-0 模型、HV 电压目录、离线天体服务、含 GCYR 专服验证及下一批工作 |
| [航天系列与工业内容](docs/24-space-program-and-industry.md) | LV 无航天、MV 材料、HV 首航至 UV 的进度、六类运输系统、发射场、方块站/太空港、研究配方与专服门禁 |
| [天体与全行星轨道画面](docs/25-celestial-simulation-and-rendering.md) | 离线星历、自转昼夜、太阳大小、日照/天气、各 GCYR 轨道与原版/RocketFlow 阴影计划 |
| [D0 解耦实现与验收](docs/23-d0-provider-implementation.md) | 行星目录、世界后端固定、功能 Mixin、客户端握手和 GCYR 往返记录 |
| [轨道工业与行星任务](docs/21-orbital-industry-roadmap.md) | GCYR/GTNN/GTCA 源码审计、GTOCore 源码与内容吸收、实物空间站、研究与资源闭环、D0-D9 开发顺序 |
| [可选后端与底层解耦](docs/22-provider-decoupling.md) | 中立航天核心、GCYR/Ad Astra 可选适配、大规模 Mixin 分工、双装内容与存档迁移 |
| [近期修复与实测](docs/20-launch-refinement.md) | 电梯、材质、轨道天空、尾焰、预载与残骸清理的实际验证和限制 |
| [GT 发射场](docs/19-launch-complex.md) | 多方块底座、巨构、电梯、登船与任务流程 |
| [GCYR 阶段接入](docs/18-gcyr-integration.md) | 已实现的单后端集成、历史任务书与当前已验证范围 |
| [独立飞行实现](docs/17-independent-flight.md) | 有界异步预载、Forge 跨维度交接、实测范围和剩余验收 |
| [独立构建与迁移](docs/16-independent-build.md) | 无 IP/Cloth 构建、旧依赖隔离和指定存档 NBT 迁移 |
| [多级火箭与载人近地任务](docs/10-crewed-orbital-mission.md) | 任务设计规格：Y8000、分级、舱内活动、离轨与回收 |
| [航天器与发射场建模规格](docs/11-spacecraft-asset-spec.md) | 128 方块三级箭、指令舱、发射架、分件/材质/喷流与 Blender 导出 |
| [P0/P1 实现与验收](docs/05-p0-p1-acceptance.md) | 历史 IP 实现、运行证据和返回保护 |
| [鞘翅验证版](docs/04-elytra-debug.md) | 早期配置、试玩命令、调试桥与运行证据 |
| [初始基线](docs/00-project-baseline.md) | 初始能力、历史运行证据和当时的待验证事项 |
| [架构决策](docs/01-technical-direction.md) | 选型、坐标、状态机、网络与渲染边界 |
| [IP 核心技术研究](docs/02-immersive-portals-research.md) | 固定版本源码、可复用机制、限制与实验 |
| [开发路线与验收](docs/03-development-roadmap.md) | 阶段依赖、首批任务、测试与停止条件 |
| [大气与门户矩形问题](docs/06-atmosphere-research.md) | 固定 IP 源码根因、融合视图、背景绘制策略 |
| [ISS 近地轨道视觉参考](docs/07-ascent-visual-reference.md) | NASA 轨道影像与 ISS 风格近地视野 |
| [审查逐项核实](docs/08-review-findings.md) | 已确认问题、修复及不成立的推断 |
| [Voxy 与行星尺度 LOD](docs/09-voxy-and-planet-lod.md) | Forge 1.20.1 兼容结论、真实世界缓存和后续集成边界 |
| [1.21 依赖审计](docs/42-1.21-dependency-audit.md) | 28 个依赖及传递依赖在 1.21/1.21.1 的同等实现、内容缺失、API 差异与迁移门禁 |

工作流的草稿、已发布版本和运行状态保存在世界存档。客户端负责编辑、显示和预演请求；运单、载荷、权限和实际动作由服务端管理。节点按已发布版本运行，选择「货物签收」只等待入库，选择「卸货并结单」等待该笔运单关闭。修改时可沿着「节点 → 运单 → 飞船 → 收货端」检查，避免用界面状态代替真实收货。

### 已有验收

[货运、电梯和遥测专服回归](tools/server_fixtures/orbital_freight/README.md) 可在独立测试世界重跑。

- 专服用真实 EV 压机、IV 组装舱和两趟 C-20 飞行跑通了上面的链。上行签收 2 件，下行入库 4 件，LP-2 输出 1 个可翻修返回舱。还验证了无电保货、重启恢复同一航天器及运单、恢复 HV 供电后一次性交付。
- 开发客户端使用项目的 [Rosetta 调试脚本](tools/flight_probe.py) 验证了节点预演、背包选择、全局流体搜索和 JEI 拖放回调。专服验收可加快飞行步进，正常存档使用游戏的飞行时序。
- 改动配方、蓝图或底层飞行后，在 Forge 工程内执行 `.\gradlew.bat devBundleStatus verifySpaceFoundations build --no-configuration-cache`。飞行和货运仍需要专服实测；量产、队伍权限与可选模组组合按改动范围各自验证。

当前实现缺口、文档校验和下一批回归用例见 [main 审计与待办](docs/44-main-audit.md)。

## 继续阅读

[独立跨维度实现](docs/17-independent-flight.md) · [GCYR 接入](docs/18-gcyr-integration.md) · [GT 发射场](docs/19-launch-complex.md) · [地月航行](docs/29-player-stations-and-static-lunar-travel.md) · [轨道采矿](docs/41-space-mining.md) · [后端解耦路线](docs/22-provider-decoupling.md)

早期 IP 研究及 P0/P1 验收记录保留在 [项目基线](docs/00-project-baseline.md)、[技术选型](docs/01-technical-direction.md) 和 [历史验收](docs/05-p0-p1-acceptance.md)。当时的目标和结论对应各自阶段。
