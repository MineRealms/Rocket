# GT 发射场：实现与验证

更新：2026-12-08。底座、原生模型、部件碰撞、电梯、登船、任务装填与回收已实现；在独立 GCYR 存档完成了一次未加速的地球轨道往返。

## 结构与成型

- GT 底座 **64 × 56 × 8**，8,073 个钢制坚固机械方块、一个控制器、六个 EV 接口。中央排焰开口、内部支柱和顶板的精确布局由 `FoundationLayout` 与 GT 结构预览给出。
- 不需要搭 136 格高的方块塔。成型后由 AssimpLoader 绘制底座、服务塔、电梯、栈桥和火箭。
- 真实方块、GT 结构、库存和能力保留。隐藏成型钢壳的外观，以模型部件碰撞替代钢壳碰撞；控制器与接口仍显示原来的 GT 方块。
- 成型后，控制器把实际安装的仓位同步给发射台。模型和模型碰撞按这些格位留出净空，移动 Hatch 并重新成型后，开口跟着换位。
- 拆任一必需方块立即取消地面操作、停止倒计时、撤销发射场模型与碰撞，原方块恢复显示。修复后重新启用。
- 缺失底座区块或控制器卸载时撤销展示；持久化 UUID，重载等待原实体，避免重复生成。成型、发射前检查火箭与服务塔净空。

局部坐标原点为底座前左下角，`+Z` 指向控制器后方。支持四个水平朝向。

| 部件 | 局部坐标 | 用途 |
| --- | --- | --- |
| 控制器 | `(60,6,-2)` | 侧边检修台上的组装、装填、发射和回收控制 |
| 可换接口钢壳 | `X=48…61, Y=6, Z=-2` | 除主控以外，任意接口钢壳均可换成对应的 Hatch |
| 检修台底板 | `X=48…61, Y=5, Z=-2…-1` | 连接底座和检修台 |

检修台需要一个物品输入、一个物品输出、一个能源输入、两个流体输入及一个流体输出。接口使用 EV 或更高档的标准 GT 仓室。两个流体输入分别接入 `gtceu:rocket_fuel` 和 `gtceu:liquid_oxygen`，系统按仓内流体识别。旧底座的 `(31,6,0)` 控制器仍可识别，正面接口也可互换。

发射台和遥测中心会显示同一份任务流程。节点给出待执行、执行中、已完成、暂停或失败状态，失败任务保留发生时的阶段。

## 操作流程

1. 按 GT 预览搭建底座，确认控制器就绪、上方无障碍。
2. 输入总线放一个 `immersiveastra:launch_vehicle_kit`，点击“组装”。实体成功生成后才扣套件。
3. 接入 **10,000 mB 火箭燃料、16,000 mB 液氧、2,000,000 EU**，放入货物及写好的 GCYR ID 芯片，点击“装填”。上限为每种流体 200 mB/t、能源 16,000 EU/t，接口电压/容量遵守 GT 规则。
4. 从塔底进电梯。上下呼叫面板右键呼叫对应楼层，轿厢面板右键切换目的楼层。等待两秒关门后移动。
5. 到上层平台，走过栈桥，右键舱门登船。控制器切换栈桥，外部呼叫面板潜行右键也可切换。
6. `R` 打开飞行任务面板，确认目标并发射。先收桥、停电梯，再倒计时。无乘员、资源不足、桥上有人、净空受阻或结构失效都会阻止发射。
7. 状态机执行上升、多级分离与下一级点火。跨界约 **Y8000**，GCYR 轨道到达基准 **Y600**。入轨可解除约束舱内活动、使用 RCS/姿态保持。
8. 返回按钮启动逆行定向、制动、服务舱分离、再入、开伞和着陆。
9. 着陆后解除座椅约束，走到舱门，**连续按 G 三秒**出舱；Shift 不直接脱离。需要低速、直立、舱压正常、出口无障碍且有落脚面，模型栈桥也可支撑。水面着陆允许入水，出舱后需自行游泳。
10. 无乘员、同维度且距场地 256 格以内的返回舱可点击“回收”。先卸货，输出满则保留未卸货物并拒绝回收；完成后投入新套件继续任务。

货舱 27 格。装填前检查整组货物能否容纳，再从输入总线提取。芯片随货物往返。确认销毁的火箭使用持久化退役记录释放任务，仅卸载的实体不会被当作销毁。

### 目的地

- 无 GCYR 使用原有主世界与 `immersiveastra:space`。
- GCYR 表面/轨道由 datapack 提供。芯片可放输入总线，驾驶员背包/副手也可提供目标。选择行星表面时先到该行星轨道，返回程序再降落至表面。
- 主世界无芯片保留原 space 路线；显式地球芯片可选择 GCYR 地球轨道。
- 协议 v5 同步服务端源高度、目标高度与方向，不依赖客户端猜测边界。客户端、服务器须用同版 jar。
- 密封舱为乘员隔离 GCYR 氧气/温度伤害，开门或出舱后不继续保护。

## 模型与碰撞

Blender 源文件：`art/spacecraft/launch_complex/asterion_launch_complex.blend`；预览 `launch_complex.png`；生成器 `tools/build_launch_complex.py`。

运行时有 41 个独立 native OBJ 部件、MTL 和共享图集；服务器碰撞源重新居中。服务塔分四段；每级火箭、返回舱、服务舱、逃逸塔、适配器面板、舱门分别维护姿态。分离残骸复用资产，碰撞跟随分离、开门、转动和桥梁伸缩。

后续底座、供给臂、出舱与声音改动见 [第二轮修订记录](20-launch-refinement.md)。下文完整任务记录来自第一轮，不能作为第二轮全部改动的运行验证。

生成器以 Minecraft 坐标设计，导出 OBJ 时转换成 Assimp 期望的 OpenGL 坐标并反转面绕序；导入后恢复原坐标与外向法线。native 资源和服务器拟合源使用同一转换，避免塔、栈桥、舱门在 Z 轴上与碰撞镜像错位；资产测试逐顶点核对两者导入后的对应关系。

碰撞使用 **AssimpLoader 拟合盒体 + 世界空间 OBB + 连续 SAT 扫掠**。封闭实心部件 solid fitting；井道、轿厢、返回舱和通道 surface fitting，保留内部空间。没有整座塔或整枚火箭的巨型立方体碰撞。

拟合缓存复用，姿态不变跳过重建，组件/盒体范围筛选后才窄相检测。站立接触携带乘员；移动部件通过相对扫掠和有限角度子步推离实体。电梯检查整个轿厢的方块障碍，门口有人不启动，桥上有人不收桥。
这是拟合 OBB 碰撞，**不是逐三角形刚体引擎**；细杆与曲面的精度取决于拟合分辨率，旋转接触采用有界子步近似。

核心、渲染与物理由主代理实现和审核。OpenCode `opencode/hy4-flash-free` 编写资产契约测试初稿，审核修正预算断言后通过；未触发额度回退。

## 实测

独立目录 `.local-cache/gcyr-client`，存档 `New World`，原生产存档未改。加载 Forge 47.4.29、GT 7.5.3、GCYR `2c5f875`、LDLib 1.0.52.a、Registrate 1.3.11、Configuration 3.1.0、ModularUI 3.3.1-SNAPSHOT、AssimpLoader 1.0.0、Oculus 1.8.0、Embeddium 0.3.31。

已验证：

- 六接口成型、拆除立即失效、库存保留、修复重成型、干净客户端重启恢复。
- native 模型加载、钢壳隐藏、28 份碰撞配置加载；查看并截图核对全场、塔、电梯、桥、舱内、轨道、开伞和着陆。
- 实际站乘电梯上下行，客户端/服务端位置一致；实际按 W 走过上层栈桥，右键舱门登船。
- 四朝向各自成型六接口，模型地板有支撑、井道保持开放、钢壳隐藏而控制器可见。远处场地实际区块卸载后没有隐藏状态或模型支撑残留，重新加载恢复成型与碰撞。
- Shift 无法直接离船，短按 G 不出舱，三秒长按后站上模型栈桥；销毁、回收和重新组装可继续下一次任务。
- GT 接口装填到上限，收桥/停车/倒计时，随后分级点火。
- 未加速地球轨道往返，根 UUID、任务 UUID、乘员关系和货物跨界保留；进入 `gcyr:overworld_orbit` 后返回主世界开伞着陆。
- 轨道生存模式中，密封舱乘员通过 GCYR 氧气/温度检查，同环境无保护对照实体受伤。
- 返回货舱清空，输出总线收到原来的 **7 个钻石和 1 张芯片**；旧舱回收后组装第二枚火箭。
- 无 GT/GCYR/AssimpLoader 的独立专服启动、太空时间查询、正常存盘退出。

原始证据：`.local-cache/launch-complex-mission.json`、`launch-complex-mission.log`、`launch-ground-recovery.json`、`launch-ground-regression.json`、`validation/independent-server.json`，以及客户端 `screenshots/launch-complex-*.png`。原始运行产物不入 Git。

朝向/卸载证据为 `.local-cache/launch-orientations.json`、`launch-unload.json`、`launch-reload.json`。首轮批量搭建并改向时记录过一次 GT 异步组装数组越界，之后四朝向与重载复测均成型；该日志的触发点未确认，未将其列为已修复项。

构建通过，16 项 Python 资产/启动器检查、独立 Java 底座布局与扫掠碰撞检查通过。截图见 [验证画面](../validation/launch-complex-20261208/)。

最后一轮修正了 native OBJ 与拟合源的 Z 轴坐标约定。客户端实际加载 jar SHA-1 `e4be94a08576c6e933c005ee883aae0a76ae7aad`；通过真实鼠标右键乘电梯和登舱，实际按键走过模型栈桥。随后 21 个地面回归检查点、EAST/SOUTH/WEST 三个附加朝向全部再次通过；总览与栈桥截图已更新为修正后的版本。完整轨道往返记录来自本次修正前，未重复整段任务。

未覆盖多人高延迟、所有行星完整任务和旧 GCYR 火箭存档迁移。GCYR 维度保留其自身天空，RocketFlow 尚未提供与本 mod space 一致的 GCYR 视觉效果。舱内保护只处理 GCYR 氧气/温度，不覆盖 GT 医疗等其他生存规则。

## 构建与复现

GT 编译库默认取 `.local-cache/gcyr-client/mods`。其他目录通过 `-PlaunchIntegrationLibs=<目录>` 提供 GT 7.5.3、LDLib 1.0.52.a、Registrate 1.3.11。GCYR、AssimpLoader 是 compileOnly，不打入本 mod。

AssimpLoader 客户端构建用 `-PbundleLwjglCore=false`，避免与 Minecraft 已带 Core 重复。独立服务端默认包保留 Core。

```powershell
# MDK 目录
.\gradlew.bat build --offline --no-configuration-cache

# ROCKET 根目录
python -m unittest discover -s tools/tests -v
python tools/build_launch_complex.py
python tools/launch_production_client.py --game-dir .local-cache/gcyr-client --stage-mods --validation-bridge --world "New World"

# 已准备的独立测试场，以下操作会修改该测试场
python tools/launch_ground_regression.py
python tools/launch_complex_mission.py
```

初始底座由 `tools/launch_foundation_suite.py` 在 Y200 检查空地后搭建，仅限独立测试目录。
`launch_complex_mission.py` 观察已登船发射的任务，入轨后启动返回并记录阶段，不是从空存档自动建造的脚本。
