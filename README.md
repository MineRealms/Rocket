# ROCKET

主世界的伙计、村庄与边境研究所由独立的 Astra 文明模组提供，见[安装与玩家说明书](docs/bandfolk/README.md)。沉浸式火箭负责航天与行星系统，也保留依赖行星设备的月球与火星遗址，见[十处文明遗址](docs/39-lunar-and-martian-sites.md)。

Development runtime bundle: [setup, pinned mods and verification](docs/38-development-runtime-bundle.md).

> 2026-12-08 目标更新：Immersive Astra 将作为拥有原创航天内容的胶水 Mod，支持可选 GCYR/Ad Astra 后端。新的真实方块空间站、GT 科研与行星任务路线见 [21 号计划](docs/21-orbital-industry-roadmap.md)，近期底层解耦和远期双装 Mixin 方案见 [22 号方案](docs/22-provider-decoupling.md)。这两份是开发计划，未实现部分已明确标注。

> 最新进度：LV 无航天内容，MV 仅基础材料，HV 已接入 P-01 探空与 L-10 无人入轨返回。新增 18 种物品、19 条配方、试车架、两种小型发射台、遥测分析台与光伏站；含 GCYR 的专服已跑通实际往返、研究与存档重启。操作、资源预算和验证边界见 [27 号首航记录](docs/27-hv-first-flight.md)。客户端新天象尚未完成，画面与碰撞仍需客户端验收。完整内容与画面计划见 [24 号](docs/24-space-program-and-industry.md)、[25 号](docs/25-celestial-simulation-and-rendering.md)。

> HV 目标已修订为玩家首次登月并返回：下一步补齐 C-20 HV 基础载人型、地球/月球两端 S-0 实物站、转移级和真空着陆器。当前无人验证只是前置，正式 HV 生存流程尚不能登月；EV/IV 用于升级驻留和重型物流，详见 [24 号第2节](docs/24-space-program-and-industry.md#2-电压与航天进度)。

> 当前跨维度实现已独立于 IP/Cloth。架构、fixture 往返实测与待验收项见 [独立飞行实现](docs/17-independent-flight.md)，构建及旧存档迁移见 [独立构建](docs/16-independent-build.md)。较早文档中的 IP 选型和实现记录为历史背景。

> 2026-12-07：载人三级火箭支持本地试玩。目标世界准备、按帧交接和相机/光影连续性已接入，完整任务、性能和多人验收仍有待办。最新实现、实测结果、复现命令与下一步 TODO 见 [载人版本当前状态](docs/12-crewed-runtime-status.md)。

Forge 1.20.1 火箭升空与太空维度项目。

当前使用独立 Forge 跨维度后端：有界目标区块预载、Ready 握手与实体交接，默认在主世界 Y=8000 跨入 Space。已有方形多级火箭、分离、舱内仪表和返回流程原型，也保留可配置的鞘翅调试飞行。轨道地形从主世界真实区块采样并缓存为低分辨率地图，由 Oculus/RocketFlow 绘制近地轨道和大气，不启用同步轨道。首次生成需要时间；地表代理仍不是逐方块完整几何。

## 技术决策

当前采用 **ROCKET 自研预载与握手 + Forge `ITeleporter` + 单活动渲染世界与有界目标世界准备 + 全景大气 Shader**。提前准备 5×5 到达区块及光照，在渲染帧开始时接管，并延续相机和光影历史。运行和构建均不依赖 Immersive Portals 或 Cloth Config，不创建门户实体或双世界递归渲染。决策、性能预算与验证边界以 [独立飞行实现](docs/17-independent-flight.md) 为准。

早期 P0/P1 的 IP 选型、实验与验收文档保留为历史记录，不代表当前独立后端已经通过其中全部测试。载人版本待验收项见 [当前状态](docs/12-crewed-runtime-status.md)。

## 文档入口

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

## 工程入口

- 工程目录：`forge-1.20.1-47.4.29-mdk/`。
- 开发客户端：根目录 `Start-Minecraft.bat` 或工程内 `run-client.bat`。
- 构建：工程内 `build-mod.bat`。
- 脚本使用 `JAVA_HOME` 或 `ROCKET_JAVA_HOME`，代理使用本机外部配置。
- 调试命令：`/rocketmod flight kit`、`launch`、`status`、`return`，均需权限等级 2。

更新：2026-12-08。近期实现与验收以 18-20、23、26、27 号文档为准，后续目标和执行计划以 21、22、24、25 号为准；12、16、17 保留独立飞行阶段记录。早期试玩命令可参考 [鞘翅说明](docs/04-elytra-debug.md)，其中 IP 后端说明已过时。
