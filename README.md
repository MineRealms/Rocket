# ROCKET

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

更新：2026-12-07。当前实现与验收以 12、16、17 文档为准；早期试玩命令可参考 [鞘翅说明](docs/04-elytra-debug.md)，其中 IP 后端说明已过时。
