# IA 太空推进材料与 GT 制造前置

## 核对范围

| IA 目标 | 可核对的版本及证据 | 配方基线 |
| --- | --- | --- |
| Minecraft 1.20.1 Forge | `forge/libs/bundle.json` 锁定 GTCEu `7.5.3`、GTCA `2.3.0` 与 GTNN `1.3.10`，三个 JAR 均在 `forge/libs/`。核对了 JAR 内语言及配方类，也用同版 GTCEu 源码定位。 | 以 GTCEu 为主线。GTNN 可覆盖部分配方。GTCA 和 GTNN 提供可选制造路径。 |
| Minecraft 1.21.1 NeoForge | `neoforge/versions/1.21.1-neoforge/gradle.properties` 锁定编译版本 `7.5.2-20260226.183513-2`。`neoforge/build.gradle` 从 GTCEu Maven 取包。`neoforge.mods.toml` 要求 GTCEu `[7.5.2,8)`。核对了同一 Maven 坐标的二进制包和源码包。 | 共同主线以 GTCEu 为准。仓库的 NeoForge 依赖声明和本地官方模组目录均未提供 GTCA/GTNN 作为运行基线。GTNN 有早期 1.21 构建记录，不能据此推断 1.21.1 与此 GTCEu 版本兼容。 |

下文的物料、配方定义和静态查找结果已经核对。IA 部件及其投料方案是研究建议。未启动游戏或 Gradle，未实测两端的 JEI、装配线研究或机器带载。`docs/38-development-runtime-bundle.md` 曾记录若干配方缺失警告，配方写入代码和游戏内成功注册仍需分别验收。

## 已证实的 GTCEu 档位材料

| 档位 | 典型 GT 结构与有损线缆 | 本档零损超导裸线 | 代表性现有部件与研究前置 |
| --- | --- | --- | --- |
| IV | 钨钢板和管，铂是通用配方线缆。 | 钐铁砷氧化物 `samarium_iron_arsenic_oxide`，6 A。IV 搅拌，5200 K EBF，IV 冷却。 | IV 马达已用钨钢、磁化钕、石墨烯线和钨缆。IV 泵和 IV 力场发生器有配方。 |
| LuV | 镀铑钯板、铌钛线缆和流体管。 | 铟锡钡钛铜氧化物 `indium_tin_barium_titanium_cuprate`，8 A。LuV 搅拌，6000 K EBF，LuV 冷却。 | LuV 马达用 HSSS、钌铱合金细线、磁化钐、铌钛，研究扫描 IV 马达。镀铑钯由钯和铑经 IV 搅拌、4500 K EBF 制成。这里已经用到铂族精炼的钌支线。 |
| ZPM | 硅岩合金板、钒镓线缆。硅岩合金粉由硅岩、铱锇合金、凯金混合，不能仅凭其 IV 搅拌档位判断整条物料链。 | 铀铑硅岩合金 `uranium_rhodium_dinaquadide`，8 A。ZPM 搅拌，9000 K EBF，ZPM 冷却。 | ZPM 马达用铱锇合金、铕细线、磁化钐与钒镓，研究 LuV 马达。Mk I 聚变可供铕。ZPM 超导需要 9000 K 热端，生产凯金线圈的组装配方为 ZPM。 |
| UV | Darmstadtium（𫟼）板、钇钡铜氧化物线缆，UV 泵／马达由装配线制造。 | 富集硅岩凯金铕铿铀合金 `enriched_naquadah_trinium_europium_duranide`，16 A。UV 搅拌，9900 K EBF，UV 冷却。 | UV 马达用三钛、镅细线、磁化钐和钇钡铜氧化物，消耗超能硅岩，研究 ZPM 马达。𫟼和三钛有 200 MEU 的聚变配方，可在 UV 装配线研究前预制原料。 |
| UHV | 中子素板／流体管，铕是通用有损电缆。 | 钌凯金镅中子素氧化物 `ruthenium_trinium_americium_neutronate`，24 A。UV 搅拌，10800 K EBF，UHV 冷却。 | `wetware_mainframe_uhv` 生产 UHV 湿件主机，装配 300000 EU/t，研究站要求 UV 和 96 CWU/t。它吃 UV 超导线及三钛框架。UHV 泵、马达、机械臂、力场发生器有条件注册，本次核对的四个包中未查到这些部件的生产配方。 |

超导列的安培数是 `cableProperties` 的单线材属性。此处的“零损”指两版 GTCEu 配方中 `wireGtSingle` 或其多股形式。原版电压额定值 `V` 为 IV 8192、LuV 32768、ZPM 131072、UV 524288、UHV 2097152 EU/t，配方常用的 `VA` 为 7680、30720、122880、491520、1966080 EU/t。通用配方线缆按 `GTCraftingComponents.CABLE` 取值。

部件名上的档位标记与配方执行功率各自独立。两端的 LuV、ZPM、UV 马达在装配线分别消耗 6000、24000、100000 EU/t。LuV 和 ZPM 分别用 EV、IV 扫描仪研究前一档马达，UV 用 ZPM 研究站并需 32 CWU/t。IA 在任务树里可以沿用部件标称档位，制造说明应列出设备和真实 EU/t。

## UHV 超导与首批引导

1. **取钌、凯金、镅和中子素。** GTCEu 铂族线在 `PlatGroupMetalsRecipes#ruthenium_tetroxide_separation` 由四氧化钌和碳出钌粉。原版硅岩线用 `impure_enriched_naquadah_solution_separation` 从不纯富集硅岩溶液离心出硫化凯金，再用 `trinium_sulfide_separation` 在 LuV、7200 K 以锌还原并冷却热锭。`FusionLoader` 的镥 + 铬聚变给 16 mB 镅，200 MEU 启动、49152 EU/t；镅 128 mB + 超能硅岩 128 mB 聚变给 32 mB 中子素，600 MEU 启动、98304 EU/t。真实输出以 `.outputFluids` 指定的流体为准，即使部分配方 ID 末尾含 `_plasma`。取粉可走标准锭模凝固并粉碎，供搅拌机入料。
2. **准备聚变与线圈。** 聚变 Mk I、II、III 的控制器逐级使用 LuV、ZPM、UV 超导裸线，分别消费 ZPM、UV、UHV 电路。Mk III 研究 Mk II，UHV 湿件主机可在 UV 装配线做出。容量按每个输入仓在 Mk I／II／III 分别增加 10／20／40 MEU 计算。Mk I 可炼 150 MEU 的铕，200 MEU 的镅、三钛和 𫟼使用 Mk II 配至少 10 个 ZPM 及以上输入仓，600 MEU 的中子素使用 Mk III 配至少 15 个 UV 输入仓。凯金 `trinium` 与三钛 `tritanium` 各有线圈，标称温度分别为 9001 K 与 10800 K。`coil_tritanium` 用 UV 组装机，吃三钛线、超能硅岩箔和熔融凯金，给最终 EBF 热端。
3. **合成超导料。** `ruthenium_trinium_americium_neutronate` 是两端已存在的 GTCEu UV 搅拌配方，运行 400 tick，钌粉 ×1、凯金粉 ×2、镅粉 ×1、中子素粉 ×2、氧气 8000 mB，配置电路 4，出粉 ×14。`FirstDegreeMaterials` 给出 10800 K、ZPM EBF 和 UHV 真空冷却 200 tick。EBF 无气配方用电路 1、1000 tick，加速配方用电路 2 和氖 25 mB。`MaterialRecipeHandler` 为每热锭生成液氦 500 mB 的冷却配方，返氦气 250 mB。成锭沿 `WireRecipeHandler` 进入裸线链。使用 UHV 超导双股线时，配方语义是 `wireGtDouble`，元素凯金本身登记的是 ZPM 有损导体。
4. **用 UV 仓引导 UHV 冷却。** 两版 `WorkableElectricMultiblockMachine#getMaxVoltage` 对两个以上并列最高档输入仓的普通多方块允许配方上限升一档。`EnergyContainerList` 按各仓电压乘安培汇总，`VACUUM_FREEZER` 用此实现。可为首冻配置两个 UV 4A 输入仓并实际供应合计至少 4 A UV，满足 1966080 EU/t 冷却配方及仓数条件。`energy_hatch_uhv` 与 `dynamo_hatch_uhv` 自己需要双股 UHV 超导线，原生 UHV 仓应列在首批成线之后。上述升档来自静态实现，建议实现时在两端都测试机壳成型、实际功率和处理上限。

中文名以实包语言键定位。GTCEu `trinium` 是凯金，`tritanium` 是三钛，`ruthenium` 是钌，`americium` 是镅，`neutronium` 是中子素。GTNN 另有 `material.gtceu.space_neutronium`，中文为“中子”，以及 `material.gtceu.neutronium_mixture`，中文为“中子素混合物”。三种中子物料须按各自 ID 处理。

## 可选附属与回退

| 已查到的附属配方 | IA 推进中的建议与回退 |
| --- | --- |
| **GTCA 2.3.0** 的 `GTCAMetals` 和 `AlloyRecipes` 确认硬铝 `gtca:dural`，MV 混铝、铜、镁、锰，HV 2800 K EBF。`GTCAMetals` 确认 `gtca:inconel718` 的 IV、3800 K EBF 属性，`CasingRecipes#inconel718_casing` 吃其板及框架。`gtca:hastelloy_n` 被自身气体容器与 IA 的条件兼容代码使用。 | IV 可用 GTCA 高温合金制造可换喷管衬或腐蚀性热端部件，输出同一 IA 部件，回退使用 GTCEu 钨钢及本档加工件。轻型支架已有 IA 硬铝替代先例，回退用基础结构材料。登记时检查最终物品、流体和所需配方可用性。 |
| **GTCA 2.3.0** 的 `gtca:neutronex` 是富集硅岩、铝、硅、铂、铀-238 合成的材料定义。实包 `SpaceChainRecipes` 的部分 UHV 电子部件反过来消耗 GTCEu 中子素、UHV 电路和高级科研。 | 可用作已成型 UHV 工厂的替代壳体或后续扩容材料。首航和首台 UHV 超导推进器继续用 GTCEu 材料。不能用 `neutronex` 抵消首条中子素生产链。 |
| **GTNN 1.3.10** 的 `GTNNRecipes` 按服务器配置选择较难的铂线、硅岩线。`GTNNConfigHandler` 两个开关默认启用。`PlatinumLine` 添加四氧化钌蒸汽裂解、蒸馏、凝固和盐酸分离，且移除对应原版工序；`NaquadahLine` 以 GTNN 脱水机给硫化凯金。终端仍给原生 GTCEu 钌和凯金。 | Forge 配方绑定最终材料 ID，文档和配方查看器分别指向启用的精炼路线。仅有 GTCEu 时按原版精炼路线。附属打开且原版工序被覆盖时，材料仍可沿附属链获得。 |
| **GTNN 1.3.10** 的 `SelfRecipes#neutronium_mixture` 用中子素混合粉和 144 mB 氦等离子体，ZPM 搅拌出 GTCEu 中子素粉；实包另对中子素添加 9000 K 吹炼属性。`RocketFuel` 登记的是 GTNN 自有燃料工艺和发电型火箭发动机。 | 中子素混合粉路线只在能独立获得混合物的整合包作为并行输入。IA 原生推进的燃料识别及飞行消费要走现有 IA/GCYR 接口。没有 GTNN 时走 GTCEu 聚变，对产出的流体应优先利用可用的凝固路径独立启动。 |

IA 可沿用 [`LunarIndustrialRecipes.java`](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/LunarIndustrialRecipes.java) 的可选资源解析思路，按注册表结果决定是否添加替代配方。`GtcaCasingMaterials` 是 Forge 的例外兼容补丁，负责补齐部分机壳需要的材料形态。`gtceu` 命名空间也可能承载 GTNN 新物料，跨版本判定应使用实际材料注册和配方来源。

## IA 部件建议与无环验收

| 推进档 | 建议的制造锚点 | 首台验收 |
| --- | --- | --- |
| IV | 钨钢热端和框架，IV 泵／马达作装配输入。钐铁砷氧化物用于首次电推供电或电源调理。 | 用现有 IV 作业、矿源和运力完成首件，IV 装备可运送下一档原料。 |
| LuV | 镀铑钯框架、铌钛供电管路、LuV 泵和铟锡钡钛铜超导线。研究用 IV 已出厂部件。 | 在 LuV 前置生产线取得首批钌系物料，LuV 设备可用原生 GT 路径供电。 |
| ZPM | 硅岩合金热结构，铀铑硅岩超导母线，ZPM 执行机构。研究用上一档已验收推进部件。 | 先用 LuV 链取得凯金原料，再建 ZPM 热端和舰用装配。第一份凯金有地面精炼入口。 |
| UV | 𫟼承力件、三钛和镅的喷管／约束组件，UV 超导供电。UV 聚变、硅岩精制与装备装配分开列作前置。 | 在投 UV 超导粉之前做出三钛 10800 K 线圈，确保 9900 K 烧结具备温度；UV 舰的第一份镅走既有聚变供给。 |
| UHV | 中子素承力层、原版 UHV 超导双股线、可制造的 UHV 电路，配已有 UV 泵或力场发生器制造 IA 专用约束段。 | 以 Mk III 聚变、UV 供电的双仓首冻取得超导线，再升级 UHV 仓，进入 IA 推进装配。首台所需关键工装和配方研究对象均由既有生产链取得。 |

建议逐阶验收零件制造、装配线带载与飞船任务解锁。GTCEu `machines.highTierContent` 两端默认关闭，启用后也需要核对目标部件是否有生产配方。若 IA 采用原生 UHV 机器，按配置启用相应内容。主线可达性至少覆盖 GTCEu 单装、Forge 带 GTCA、Forge 带 GTNN，以及 Forge 双附属实包。首批材料由上一级可造设备供给，目标天体可提供复供或更高产率。

## 定位与出处

- Forge 固定实包见 [`forge/libs/bundle.json`](../../forge/libs/bundle.json)，GTCEu 同版原始源码见 [7.5.3 Forge 发布标签](https://github.com/GregTechCEu/GregTech-Modern/tree/v7.5.3-1.20.1) 和 [GTCEu Maven 7.5.3 源码包](https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.20.1/7.5.3/gtceu-1.20.1-7.5.3-sources.jar)。NeoForge 的精确版本见 [`gradle.properties`](../../neoforge/versions/1.21.1-neoforge/gradle.properties)、[7.5.2 快照源码包](https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.21.1/7.5.2-SNAPSHOT/gtceu-1.21.1-7.5.2-20260226.183513-2-sources.jar)及 [同版二进制包](https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.21.1/7.5.2-SNAPSHOT/gtceu-1.21.1-7.5.2-20260226.183513-2.jar)。
- GTCEu 数据类从 `com/gregtechceu/gtceu/` 下查找。Forge 材料类在 `common/data/materials/`，NeoForge 在 `data/material/`，定位 `ElementMaterials`、`FirstDegreeMaterials`、`SecondDegreeMaterials`。两端配方类在 `data/recipe/` 下查找 `GTCraftingComponents`、`misc/{AssemblyLineLoader,CircuitRecipes,ComponentRecipes,FusionLoader,MachineRecipeLoader,MetaTileEntityMachineRecipeLoader}`、`serialized/chemistry/{MixerRecipes,NaquadahRecipes,PlatGroupMetalsRecipes}` 和 `generated/{MaterialRecipeHandler,WireRecipeHandler}`。机器行为查 `WorkableElectricMultiblockMachine`、`EnergyContainerList`、`GTMultiMachines.VACUUM_FREEZER`。原始定位示例见 [Forge 合金和超导搅拌配方](https://github.com/GregTechCEu/GregTech-Modern/blob/v7.5.3-1.20.1/src/main/java/com/gregtechceu/gtceu/data/recipe/serialized/chemistry/MixerRecipes.java)和 [Forge 聚变配方](https://github.com/GregTechCEu/GregTech-Modern/blob/v7.5.3-1.20.1/src/main/java/com/gregtechceu/gtceu/data/recipe/misc/FusionLoader.java)。
- GTCA 的具体材料、空间配方以本地 `gtca-1.20.1-2.3.0.jar` 的 `net/mordgren/gtca/common/data/materials/GTCAMetals.class`、`data/recipe/{AlloyRecipes,CasingRecipes}.class` 和 `data/recipe/permachine/SpaceChainRecipes.class` 为证。公开项目用于确认项目来源。 [MineRealms GTCA fork](https://github.com/MineRealms/GregTech-Community-Additions)
- GTNN 配方以本地 `gtnn-1.3.10.jar` 的 `dev/arbor/gtnn/data/recipes/{PlatinumLine,NaquadahLine,SelfRecipes,RocketFuel}.class`、`data/materials/{FirstMaterials,SecondMaterials,AdjustGTMaterials}.class`、`config/GTNNConfigHandler$ServerConfigs.class` 和 `assets/gtnn/lang/zh_cn.json` 为证。 [GT-- 1.3.10 Forge 发布页](https://modrinth.com/mod/gtnn/version/1.3.10)
