# GCYR 深度融合任务书与改造计划

状态：M1/M2 与 GT 发射场完整流程已实现；GCYR 地球轨道往返、分级、返回着陆、货物回收已实测。其他行星完整任务与多人仍待验证。
更新日期：2026-12-08。

> 后续目标已更新：Immersive Astra 定位为拥有独立内容的胶水 Mod，GCYR 与未来的 Ad Astra 均为可选后端；双装共有星球以 Ad Astra 为主，保留差异内容。本文件保留已实现的 GCYR 阶段方案与实测记录。后续执行以 [轨道工业与行星任务](21-orbital-industry-roadmap.md)、[可选后端与底层解耦](../22-provider-decoupling.md) 为准；近期先解耦，远期通过分组 Mixin 完成双装融合。

---

## 1. 任务书

### 1.1 背景

GCYR（Gregicality Rocketry）是 GregTech Modern 生态的太空模组，拥有行星/轨道维度、星球 datapack、氧气/温度环境、天空渲染、空间站与卫星。它的火箭是“多方块扫描成方块集合实体 + GTCEu 流体燃料 + Y600 直传目标维度”的流程。

ROCKET / Immersive Astra 拥有自研的沉浸式火箭管线：128 格方形三级箭、程序化分级、舱内活动与仪表、Y8000 有界预载 + Ready 握手 + Forge `ITeleporter` 无缝跨维度、RocketFlow/Oculus 全景大气、再入/开伞/着陆/出舱。

### 1.2 目标

在 **不修改 GCYR 源码、不复制 GCYR 代码** 的前提下，以独立 addon 形式（Form A）让 GCYR 生态中的火箭流程被 Immersive Astra 完整替换：

- GCYR 的旧火箭不再可生成、不可点火，也不使用其飞行/转移逻辑。
- 正式流程改为 GT 多方块底座、AssimpLoader 巨构、电梯登船和飞行任务面板；管理员可用 `/ia op flight site`、`/ia op flight board` 调试，乘员使用 `/ia flight launch` 和 `/ia flight return`。具体分批实施见 [发射场计划](19-launch-complex.md)。
- GCYR 的行星/轨道维度作为目的地：玩家用 GCYR 的 ID 芯片/行星选择器选定目标，Immersive Astra 负责上升、跨维度、再入与着陆。
- GCYR 的星球数据、重力/大气/温度、天空渲染、空间站/卫星等系统继续作为规则与表现来源。
- 缺少 GCYR 时，Immersive Astra 保持原有 Overworld ⇄ `immersiveastra:space` 流程，行为不变。

### 1.3 非目标

- 保留或维护 GCYR 的方块扫描组装、旧火箭燃料消耗逻辑和方块火箭 UI；新的 GT 仓室和能源接口由我们的发射场使用。
- Fork/合并 GCYR 源码，或把 GCYR 代码复制进 Immersive Astra。
- 同步轨道、任意行星表面完整气动再入求解器（后续可选）。
- 以牺牲旧存档兼容为代价强制替换（旧 GCYR 火箭 NBT 需迁移或明确报废）。

### 1.4 交付物

- `cn.minerealms.ImmersiveAstra.gcyr` 集成包：门禁、Mixin、行星路线适配。
- `dimension/FlightEnvironment`、`FlightRoute`、`PlanetRegistry` 多维度路线抽象。
- `FlightTransferCoordinator` 与客户端飞行状态/交界的路线化改造。
- `RocketEntity` 对任意固体行星维度的着陆/再入支持与 ID 芯片目的地解析。
- 构建与实测证据、复现命令、已知限制说明。

### 1.5 验收标准（DoD）

1. GCYR + GTM 客户端同时加载 Immersive Astra 与 GCYR，无 mixin 应用错误、无 `NoClassDefFoundError`。
2. GCYR 旧火箭流程失效：`setRocketBuilt` 被取消，`startRocket`/`goToDestination` 不执行。
3. `/ia op flight site` → `/ia op flight board` → `/ia flight launch` 可在 GCYR 行星表面（如 Luna/Mars）起飞，经 ID 芯片选定目的地完成往返。
4. 无 ID 芯片时，默认路线为当前行星表面 ⇄ 其轨道维度。
5. 跨维度沿用有界预载 + Ready 握手 + 帧边界交接，无加载界面；玩家、火箭 UUID、任务 ID、乘坐关系保留。
6. 着陆/开伞/出舱在目标行星维度可用；非固体轨道维度不会误判为可着陆。
7. 旧 Overworld ⇄ `immersiveastra:space` 流程回归通过，无行为变化。
8. 不依赖 Immersive Portals / Cloth Config。

---

## 2. 技术决策

| 决策 | 结论 | 原因 |
| --- | --- | --- |
| 集成形态 | 独立 addon，可选依赖 `gcyr` | 保持 Immersive Astra 可独立运行；不 fork GCYR，规避 LGPL 代码复制 |
| 编译依赖 | `compileOnly` 固定 GCYR 快照 jar（`2c5f875`） | 可引用 `PlanetData`/`Planet`，运行时不打包 |
| 运行时门禁 | `GcyrBridge` + `required:false` mixin 配置 + `GcyrMixinPlugin` | 缺 GCYR 时 mixin 不应用，旧流程不变 |
| 旧火箭处置 | 取消 `RocketScannerMachine.setRocketBuilt(true)`、`RocketEntity.startRocket/goToDestination` | 最小接缝实现“流程替换”，避免行为级接管私有状态 |
| 目的地抽象 | `FlightEnvironment` + `FlightRoute` + `PlanetRegistry` | 取代 Overworld/space 二元硬编码，支持任意维度对 |
| 目的地选择 | 读取驾驶员背包/副手 `gcyr:id_chip` 的 `gcyr:current_planet` | 复用 GCYR 行星选择器，无需重做 UI |
| 坐标映射 | 路线携带 `sourceBoundaryY`/`targetBoundaryY`，`offset = target - source` | 与既有 `FlightTeleporter`/`ArrivalChunkLease` 兼容，无需改签名 |
| 渲染共存 | Overworld、`immersiveastra:space` 和 GCYR 地球轨道共用地球大气及 RocketFlow 管线；其他 GCYR 行星保留原天空 | 地球轨道保持连续高度和黑空，避免默认轨道云雾覆盖 |
| 许可 | 仅 Mixin/接口引用 GCYR，不复制源码 | GCYR LGPL-3.0 合规 |

---

## 3. 改造计划

### M0 研究（完成）

- 克隆 GCYR `1.20.1`（`2c5f875`），产出 API/Mixin 接缝目录。
- 审计 Immersive Astra 全部硬编码 Overworld/space 点。
- 确定 Form A + “只用我们流程，借 GCYR 星球与维度”的路线。

### M1 编译桥与旧流程屏蔽（完成）

- `build.gradle`：`compileOnly files(libs/gcyr-...2c5f875.jar)`；manifest 增加 `immersiveastra.gcyr.mixins.json`。
- `mods.toml`：可选依赖 `gcyr`，`ordering="AFTER"`。
- `GcyrBridge`、`GcyrMixinPlugin`、`RocketScannerMachineMixin`、`RocketEntityLaunchMixin`。
- 路线抽象骨架；`FlightTransferCoordinator` 改用 `Session.route`。
- 验证：`gradlew build --offline` 通过。

### M2 多目的地飞行（代码完成，构建通过）

- 路线感知：`eligible`、`distanceToBoundary`、`approachingBoundary`、`belowReturnBoundary`、`holdBeforeBoundary`、`preventUnpreparedCrossing`、`altitude`、`send` 全部改为路线驱动；legacy 分支保持原数值。
- 客户端：`ClientFlightState` 的 altitude/phase/hold/flightEligible、`ClientFlightHandoff.validEnvelope` 与 offset 路线化。
- 目的地注入：`GcyrPlanets.routeTo`、`destinationFrom(ItemStack)`、`RocketEntity.destinationOverride` 及 NBT 持久化，board/launch 自动扫描 ID 芯片。
- 着陆/再入：`solidSurfaceDimension()`、`visualAltitude()`、上升剖面跨度参数化；非 legacy 轨道到达放宽 `safeOrbit`。
- 渲染：GCYR 地球轨道接入连续地球天空，并移除该维度的 GCYR 独立天空覆盖；其他行星自动走 GCYR 天空。

### M3 实测（地球轨道任务通过，逐行星验证待续）

- 用生产客户端库 + GTM 7.5.3 + LDLib + Registrate + Configuration 3.1.0 + ModularUI 3.3.1 + GCYR 快照 + 本 mod 组装测试 profile。
- 已修复启动目录：启动器增加 `--game-dir`，从结构化参数生成 argfile，目录中不再残留生产 profile 路径。
- 已进入独立存档：GCYR `2c5f875`、GTM 7.5.3 与 `immersiveastra` 同时加载，两个 GCYR 接管 Mixin 实际应用；发射场底座完成成型、拆除失效、物品保留与重启恢复检查。
- 已完成未加速地球任务：GT 装填与登船、收桥/停车、分级点火、Y8000 跨界进入 `gcyr:overworld_orbit`、轨道机动、服务舱分离、主世界开伞着陆和货物卸回。根 UUID、任务 UUID、乘员与货物保留。
- 修正表面目标先进入该行星轨道的路线，以及非主世界 COAST 提前停止的问题。协议 v5 同步源/目标高度和方向，解决客户端默认路线与芯片路线不一致。
- 密封舱通过 GCYR 氧气/温度检查；无保护对照实体受伤。开门/出舱后退出保护。
- 地球轨道天空、星空、大气、广域地形缓存及 RocketFlow 连续管线接入完成。GCYR 共享轨道维度类型，地球天空按当前世界键选择；其他行星不替换。
- 提前准备 25 个到达区块，准备窗口为 512 至 2048 格并随速度增长；第三级点火、滑行和分离期间保持同一会话。完整自然任务的 Oculus 世界重生流程耗时 50.7/45.2 ms，末段原版测试 111.3 ms，仍有渲染器重建成本。详见 [修订与验证](20-launch-refinement.md)。
- 尚需验证 Luna/Mars 等其他行星完整往返、多人和旧存档迁移，不能用地球任务替代。

### M4 行星物理与环境细化

- 按行星参数化重力、大气密度、轨道半径/MU、上升/再入剖面。
- 与 GCYR 氧气/温度、太空服、压力的交互验收。
- 逐行星地形着陆精度、开伞阈值、月/火重力差异。

### M5 多人、性能与发布

- 多玩家/高延迟、8 会话与跨维度预算压测。
- 跨界帧停顿复测（目标不劣于当前 legacy 水平）。
- 旧存档 GCYR 火箭迁移/报废策略。
- 分发说明：需要 GCYR + GTM + LDLib + Registrate + Configuration + ModularUI；可选 JEI/EMI/Jade/Curios。

---

## 4. 当前状态

- 代码：M1/M2 完成，`gradlew build --offline` 成功；jar 内含集成类、mixin 配置与可选依赖。
- 实测：独立 GCYR profile 已完成 GT 发射场登船到地球轨道再返回的任务；详见 [发射场实现与验证](19-launch-complex.md)。
- 无 GT/GCYR 的独立专服启动通过，太空维度时间查询成功并正常存盘关闭；这只验证服务端启动，不代表完整飞行回归或无 GT 客户端已测。
- 已知环境限制：GCYR 源码构建与缓存依赖版本漂移；部分 Gradle 离线/在线解析受阻，因此采用“复制生产客户端 + 手放 jar”的实测路径。
- 未验证：其他行星完整任务、多人、旧 GCYR 火箭迁移、无 GT/GCYR 客户端启动。本轮专服无依赖验证仅覆盖启动。

---

## 5. 风险与开放问题

1. **依赖版本漂移**：GCYR 快照面向 GTM 7.5.1 / LDLib 1.0.40，实测使用 7.5.3 / 1.0.52，可能存在 mixin/API 差异。
2. **行星物理近似**：当前路线用 Earth 半径/MU 与统一轨道到达高度，着陆精度与重力差异仅为粗粒度。
3. **客户端行星数据时序**：跨界包 v5 已携带权威源/目标高度和方向；行星资料 UI 等其他功能仍依赖 GCYR 数据同步。
4. **渲染边界**：RocketFlow 已扩展 GCYR 地球轨道并共享管线和相机历史；其他行星暂未接入这套地球专用效果。区块预加载不能消除所有渲染器切换工作，须依据整段重生及帧耗时验证。
5. **存档兼容**：GCYR 旧火箭 NBT 与 `gcyr:*` 维度存档的迁移/报废策略未定。
6. **分发复杂度**：运行需要 GTM 全家桶，用户安装门槛高。

---

## 6. 复现命令

```powershell
# 构建
.\gradlew.bat build --offline --no-configuration-cache

# 独立测试 profile，保留原生产 profile
python tools/launch_production_client.py --game-dir .local-cache/gcyr-client --stage-mods --validation-bridge --world "New World"
python tools/launch_complex_suite.py status

# 旧 legacy 回归
python tools/launch_production_client.py --stage-mods --oculus --validation-bridge --world ROCKET-Crewed-Test
python tools/independent_flight_suite.py rocket
```

## 7. 阶段目标与后续方向

本阶段已经围绕 GCYR 建立沉浸式发射、跨维度、再入和回收入口，完整其他行星任务仍待验证。后续将这些能力放入中立航天核心，GCYR 改为可选适配后端，通过 Mixin 接入任务和站点规则，并保留其材料、行星、环境和卫星差异内容。

新的正式玩法要求真实方块空间站作为跨天体出发与补给节点，接入 GT 扫描/研究及可选 GTNN、GTCA 工业。Ad Astra 单装和双装归并属于远期任务；底层解耦列为下一阶段 D0，详见 21、22 号文档。
