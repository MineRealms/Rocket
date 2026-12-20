# 附属电梯注册与配方接管

IA 同时提供运输电梯和工业模块。本次接管 GTCA 的同用途主控制器，旧控制器的装配线制造和配套研究在配方生成阶段一起退出。原外壳和机电零件继续作为 GTCA 物料供应给 IA 工程。

| 项目 | 处理 | 依据 |
| --- | --- | --- |
| GTCA 主控制器 `gtca:space_elevator` | 双端跳过原多方块控制器注册；原控制器的方块、物品和方块实体不进入注册表。跳过源装配线作业 `space_elevator_controller`，该作业自己的研究条目随作业退出。 | 两端 GTCA 2.3.0 JAR 的 `GTCAMachines` 和 `GTCAMachinesRecipes` 均有相同的独立声明。全 JAR 字段引用检查只找到这一条读取主控制器的原配方。 |
| GTCA 电梯外壳、内结构、支撑、缆绳、各档电机、模块及其它机器 | 保留附属原注册和制造法。IA 重型电梯可用 GTCA 底壳、内结构及电机，墙面也可选 GTCA 支撑和底壳。GTCA 的原机旁模块仍按该附属自己的结构规则处理。 | [Forge 重型模块](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/elevator/HeavyElevatorModules.java) · [NeoForge 重型模块](../../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/elevator/HeavyElevatorModules.java) · [Forge 墙面材料](../../forge/src/main/resources/data/immersiveastra/tags/blocks/elevator_wall_finishes.json) · [NeoForge 墙面材料](../../neoforge/src/main/resources/data/immersiveastra/tags/block/elevator_wall_finishes.json) |
| GCYR 主控制器 `gcyr:space_elevator` | 按 GCYR 原路线装配，用于制造戴森球零部件；IA 电梯承担运输和独立工业机位。 | GCYR 独立的戴森球配方类型与加载器，调用的是 GCYR 自己的控制器。 [GCYR 快照源码](https://github.com/Argent-Matter/gcyr/blob/2c5f87502ba4357ed3ea9f341535a6ad31d3d4c6/src/main/java/argent_matter/gcyr/data/recipe/DysonSphereRecipeLoader.java) |
| GCYR 火箭与扫描器 | 原设备、配方及各星球宿主继续提供现有 IA 的接入点。Forge 的扫描和飞行 Mixin 从这些入口接管流程。 | [Forge 飞行入口](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/gcyr/mixin/RocketEntityLaunchMixin.java) · [Forge GCYR 签名检测](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/compat/GcyrCompatibility.java) |
| GTNN 燃料、机壳、UV 硅岩反应堆 | GTNN 没有与 IA 电梯重叠的主控制器，燃料与机壳服务现有产线。Forge 的 UV 硅岩反应堆兼容转换仍发生在同一原配方构建过程中。 | [GTNN 导线兼容](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/gcyr/mixin/GtnnNaquadahReactorRecipeMixin.java) · [现有月球工业](../31-lunar-industrial-recipes.md) · [现有行星工业](../57-planet-industries.md) |

## 接管时机与验证

- [共享接管代码](../../common/src/main/java/cn/minerealms/ImmersiveAstra/core/feature/ExternalElevatorTakeover.java)在 Mixin 预检阶段从各加载器已发现的 GTCA 模组文件读取两段目标声明。Forge 1.20.1 的 ModLauncher 不提供 Mixin 服务的未变换字节码读取，旧写法在启动阶段失败并跳过接管；修正后两端直接读取模组文件。只有注册端和配方端都匹配才启用。注册端检查字面名称、GTCA Registrate 属性、最终注册调用和目标控制器字段。配方端检查明确的配方名称、装配线配方类型、同一控制器的输出引用及保存调用。两处只编辑各自经过匹配的直线语句。
- JEI 的同名结果应分属 IA 和 GCYR。GTCA 旧主控制器缺少可展示物品和生产配方，真实客户端验收时按命名空间核对。GTCA 的旧控制器显示资源仍随附属 JAR 保留，GTCA 的部件物品和配方应能继续在 JEI 查询。
- 使用 Forge 的 `gtca-1.20.1-2.3.0.jar` 和本地 NeoForge 构建的 `gtca-1.21.1-2.3.0-neoforge.jar` 运行离线字节码检查。两份均通过模组文件路径预检、仅缺一侧时拒绝应用的检查、目标编辑、ASM `BasicVerifier`、序列化重读以及整份 JAR 的控制器字段读取审计。该验证覆盖目标语句的字节码和副作用边界。
- Forge 1.20.1 与 NeoForge 1.21.1 的服务器探针均查到旧控制器缺席、旧制造配方列表为空、原底壳和结构配方可用，Mk I–V 电机及研究、GCYR 电梯与戴森球配方均在配方管理器中。两端最终均报告 `IA_PLANET_PROBE_OK`。
- 回归验收时在每端核对方块与物品注册表中无 `gtca:space_elevator`，查询装配线无 `space_elevator_controller`，有 GTCA 的外壳与机电配方。用真实 JEI 查找 IA 地面与轨道端、GCYR 戴森球设备、GTCA 外壳与电机，并确认 GTCA 主控制器和主控制器制造条目缺席。JEI 搜索结果仍需用客户端核验。
- 曾放置原 GTCA 控制器的存档应先在原装包中清点或拆除该控制器。旧控制器无自动迁移，IA 地面端和轨道端需使用各自的建造与配对流程。
