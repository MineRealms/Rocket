# ROCKET

> 当前跨维度实现已独立于 IP/Cloth。架构、fixture 往返实测与待验收项见 [独立飞行实现](docs/17-independent-flight.md)，构建及旧存档迁移见 [独立构建](docs/16-independent-build.md)。下方 IP 选型与鞘翅介绍为历史背景。

> 2026-12-07：载人三级火箭已进入集成测试。当前是未完成的开发快照，存在舱壳缺口、性能和喷流问题。最新实现、实测结果、复现命令与下一步 TODO 见 [载人版本当前状态](docs/12-crewed-runtime-status.md)。下方鞘翅介绍保留为历史背景。

Forge 1.20.1 火箭升空与太空维度项目。

当前为鞘翅飞行验证版：使用真实 IP 水平门户、目标预热与 Ready 握手往返太空。轨道地形从主世界真实 FULL 区块采样、持久缓存为低分辨率地图，Oculus shader 将其投影到大范围曲面并计算大气。Y=1400 至 Space 任意高度保持同一近地轨道视图，不启用同步轨道。首次生成需要时间；当前是稀疏地表 LOD，不是逐方块完整几何。下降返回不要求鞘翅，另有防虚空兜底。火箭实体待后续实现。

## 技术决策

第一版采用 **Immersive Portals Forge 3.0.7 作为跨维度后端 + ROCKET 自研飞行、行星代理、大气渲染**。先验证跨维度往返与载具状态，再扩展视觉效果。该决策允许首版继续依赖 IP；移除依赖需要另立架构决策。

当前 P0/P1 优先验证玩家跨界、失败恢复和高度视觉；火箭模型与载具物理属于 P2。版本边界和实测结果见 [P0/P1 验收](docs/05-p0-p1-acceptance.md)。

## 文档入口

| 文档 | 内容 |
| --- | --- |
| [独立飞行实现](docs/17-independent-flight.md) | 有界异步预载、Forge 跨维度交接、实测范围和剩余验收 |
| [独立构建与迁移](docs/16-independent-build.md) | 无 IP/Cloth 构建、旧依赖隔离和指定存档 NBT 迁移 |
| [多级火箭与载人近地任务](docs/10-crewed-orbital-mission.md) | 新任务方案、Y8000、分级、舱内活动、离轨与回收；尚未实现 |
| [航天器与发射场建模规格](docs/11-spacecraft-asset-spec.md) | 128 方块三级箭、指令舱、发射架、分件/材质/喷流与 Blender 导出 |
| [P0/P1 实现与验收](docs/05-p0-p1-acceptance.md) | 当前实现、运行证据、返回保护和后续边界 |
| [鞘翅验证版](docs/04-elytra-debug.md) | 当前配置、试玩命令、调试桥与运行证据 |
| [当前基线](docs/00-project-baseline.md) | 已实现能力、历史运行证据、待验证事项 |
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

更新：2026-11-25。00 文档是实施前快照，当前实现与验收以 05 文档为准。详细操作见 [试玩说明](docs/04-elytra-debug.md)。
