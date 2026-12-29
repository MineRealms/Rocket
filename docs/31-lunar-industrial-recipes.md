# GTNN / GTCA 月球工业可选配方

Forge 1.20.1 和 NeoForge 1.21.1 均提供 GTNN、GTCA 可选制造路线。每条路线取决于对应模组及物料是否已注册。下表保留 2026-12-09 对材料 ID、来源和配方的核对结果。

实物采样、月面装卸与存档恢复的覆盖范围见[双端回归记录](audit/2026-12-20-belt-and-freight.md#历史审计边界与仍有效结论)。

## 1. 源码依据

按 21 号文档固定的提交核对，均取自 MineRealms 的公开 fork：

| 项目 | 仓库与提交 | 版本 | 说明 |
| --- | --- | --- | --- |
| GTNN / GT-- | `MineRealms/GTNN` `main`，`b799fc86a6556372edd0c53381ffed1a7a9048a2` | 1.3.10 | 与 21 号一致；上游 `Arborsm/GT--` `kotlin` `c81ba3ee` 的相关材料、矿脉和燃料文件无差异 |
| GTCA | `MineRealms/GregTech-Community-Additions` `sunlit/gt-addon-linkage-20261112`，`a32de850cabe2433893b44488eea621f0ee9b9a7` | 2.3.0 | 与 21 号一致；下文行号以该提交为准 |
| GTM | `GregTechCEu/GregTech-Modern` 标签 `v7.5.3-1.20.1` `91a79b8a` | 7.5.3 | 机器槽位、物品/流体命名规则、高炉线圈温度 |

只引用上述 Mod 的注册 ID，没有复制其代码或资源；GTNN 为 AGPL-3.0，本项目不链接其类。实际专服冒烟应使用与本表一致或经确认兼容的 jar。

## 2. 材料 ID 与可达性

| 注册 ID | 类型 | 来源 | 上游路径（均不需要 EV/IV） |
| --- | --- | --- | --- |
| `gtca:dural_plate` | 物品 | GTCA `GTCAMetals.java:61` | Al 9 + Cu 2 + Mg 1 + Mn 1 粉，MV 搅拌机 210 t → 13 硬铝粉（`AlloyRecipes.java:34`）；HV 电力高炉 2800 K（`blastTemp(2800, LOW, VA[HV], 360)`，坎塔尔线圈 2700 K + HV 档 100 K）→ 锭 → 板 |
| `gtca:dural_frame` | 物品 | 同上，`GENERATE_FRAME` | 硬铝锭/杆按 GTM 通用框架配方制造 |
| `gtca:diisononyl_phthalate` | 流体 | GTCA `GTCAFuels.java:27` | 邻二甲苯（原油/轻重油蒸馏 30 EU/t）+ 氧气 → 邻苯二甲酸酐（化学反应釜 30 EU/t）；辛烷（MV 蒸馏塔，GTM `PetrochemRecipes.java:271`）→ 辛烯（30 EU/t）→ 异壬醇（30 EU/t）；两者在化学反应釜 60 EU/t 合成 DINP 3000 mB（`ChemGenFuels.java:24`） |
| `gtceu:kaolinite_dust` | 物品 | GTNN `SecondMaterials.kt:104`，命名空间为 `gtceu` | 主世界 Y30–70 高岭石矿脉（`GTNNOres.kt:21`），LV 研磨 |
| `gtceu:wollastonite_dust` | 物品 | GTNN `SecondMaterials.kt:100` | 主世界 Y120–200 硅灰石矿脉（`GTNNOres.kt:48`），LV 研磨 |

物品 ID 遵循 GTM 默认 `<材料>_<前缀>`；单一液态流体使用材料名（`FluidStorageKeys.prefixedRegisteredName`）。

### 已核对但排除

| 候选 | 原因 |
| --- | --- |
| GTNN 过氧化氢（生命保障/供氧） | 循环所需乙基蒽醌首批来自苯酐，GTNN 苯酐配方为 EV（`RocketFuel.kt:105`），违背 HV 首登门槛 |
| GTNN 防辐射板 `gtnn:plate_radiation_protection` | EV，需硅岩合金致密板 |
| GTCA 氮化硅 / Silamid | 相关配方 1920 EU/t（EV） |
| GTCA 活性炭过滤网 `gtca:carbon_filter` | EV |
| GTCA 纯水 I 级 | LuV |
| GTCA 钽合金 60/61 | 3300 K 高炉需镍铬线圈及钽供应，本批未完成 HV 全链核对 |
| 沸石（CO₂ 吸附） | GTM 基础矿物，不属于 GTNN 提供的材料 |

## 3. 配方

全部在 HV 组装机执行（GTM 7.5.3 上限：9 物品输入、1 流体输入），`VA[HV]` = 480 EU/t。ID 为 `immersiveastra:lunar_industrial/<provider>/<name>`。基础路线指主线 `LunarRecipes` / `HvRecipes` 的同产物配方。

| ID | 需要 | 输入 | 输出 | 耗时 | 相对基础路线 |
| --- | --- | --- | --- | --- | --- |
| `gtca/docking_collar_dural` | GTCA | 硬铝板 4、不锈钢板 2、钢环 2、HV 密封件 4、HV 电动机、HV 集成电路 | `docking_collar` ×1 | 450 t | 硬铝替代 4 钢板，快 50 t |
| `gtca/lunar_lander_dural` | GTCA | 硬铝框架 2、铝板 4、储罐板 4、HV 泵、HV 电动机、HV 传感器、P-01 航电 | `lunar_lander` ×1 | 800 t | 硬铝框架与铝板替代钢板，快 50 t |
| `gtca/s0_station_frame_dural` | GTCA | 硬铝框架 1、硬铝板 4、HV 密封件 2、钢环 2 | `s0_station_frame` ×4 | 360 t | 同产量，替代 4 钢 + 4 铝板，快 90 t |
| `gtca/hv_seal_plasticized` | GTCA | 橡胶板 1、钢环 1、DINP 144 mB | `hv_seal` ×4 | 120 t | 橡胶用量减半，改用 HV 档并耗 DINP |
| `gtca/hv_eva_kit_plasticized` | GTCA | 橡胶板 2、玻璃、HV 密封件 2、HV 锂电池、红石粉 2、钢板 2、生命维持补给筒 1、DINP 500 mB | `hv_eva_kit` ×1 | 600 t | 橡胶 4 → 2，增塑服层 |
| `gtnn/hv_thermal_shield_ceramic` | GTNN | 高岭石粉 4、硅灰石粉 2、钢板 2、不锈钢板 2、HV 密封件 2、铜板 2 | `hv_thermal_shield` ×1 | 600 t | 陶瓷替代 6 碳粉，快 100 t |
| `gtca_gtnn/hv_thermal_shield_dural_ceramic` | GTCA + GTNN | 硬铝板 2、高岭石粉 8、硅灰石粉 4、HV 密封件 4、铜板 4 | `hv_thermal_shield` ×2 | 900 t | 每件仍耗等量陶瓷/密封/铜，以 1 硬铝板替代 2 钢 + 2 不锈钢板；两件 900 t（陶瓷路线 1200 t） |

联合配方的收益来自额外的硬铝产线和耗时，不是免费复制：每件热盾仍消耗完整的陶瓷、密封与铜材。所有产物为无材料信息的自有物品，不产生 GT 回收配方，不存在输入/输出循环。没有产出 `lunar_sample`、`lunar_data`、`hv_crew_certificate`、`hv_vacuum_certificate`。主线已有的 `compat/gtca/c20_stage2_dural`、`compat/gtca/lunar_transfer_stage_dural` 未重复。

### 缺失处理

两端按模组与物料分别检查。每个外部 ID 先 `containsKey`，再拒绝 `minecraft:air` / `Fluids.EMPTY` 默认值；任一所需 ID 缺失时整条配方不注册。不引用 GTNN / GTCA 类，因此缺少扩展时也不会触发类加载。

| 环境 | 注册条数 | 配方 |
| --- | --- | --- |
| GTM + GCYR | 0 | — |
| + GTNN | 1 | `gtnn/hv_thermal_shield_ceramic` |
| + GTCA | 5 | 五条 `gtca/*` |
| + GTNN + GTCA | 7 | 以上全部及联合热盾 |

## 4. 推进剂

本批不新增燃料配方，沿用 GTNN 产线（`RocketFuel.kt`）：

| 流体 ID | 性质 | GTNN 产线 |
| --- | --- | --- |
| `gtceu:diesel` | GTM 柴油 | 原料 |
| `gtceu:kerosene` | 煤油，纯燃料 | 柴油 250 mB → 煤油 150 mB，MV 蒸馏室 |
| `gtceu:rp_1_rocket_fuel` | 精制 RP-1，**纯燃料**，需另配氧化剂 | 煤油 20 mB → 15 mB，MV 蒸馏室 |
| `gtceu:rp_1_mixed_fuel` | RP-1 与氧气的**预混推进剂，已含氧化剂** | RP-1 500 mB + 氧气 2000 mB → 1000 mB，HV 化工厂（不锈钢外壳） |

加注逻辑必须把预混燃料作为单组元装填，不能再配液氧；纯 RP-1/煤油才与 LOX 组合。检查脚本禁止本文件中的配方触及推进剂。

## 5. 注册检查与原始验证记录

现行 [Forge 测试](../forge/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/IndustryGameTests.java)和 [NeoForge 测试](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/compat/industry/IndustryGameTests.java)都按材料可用性核对 7 个 `lunar_industrial/` 配方 ID。GTCA 独有 5 条，GTNN 独有 1 条，两者合用另有 1 条。下表记录 2026-12-09 的单次验证。要确认发行组合，仍需在对应环境逐一核对注册结果和生存获取途径。

| 项目 | 状态 |
| --- | --- |
| 源码契约 `python -I tools/check_lunar_industrial_recipes.py` | 通过：7 条、ID 前缀/唯一、HV、槽位、守卫、禁止产物、无循环、不与主线重名；四环境差异如上表。另以四种人为破坏（禁止产物、未守卫变量、EV 引用、超流体槽）确认脚本会失败 |
| 编译 | 通过（定向）：JDK `--release 17`，以 Gradle 解析的 `compileClasspath`（Forge 47.4.29 映射 jar、GTM 7.5.3 SHA-1 `2e9de016…`、LDLib 1.0.52.a、Registrate MC1.20-1.3.11）编译本类及其引用的 `HvContent`、`LunarContent`，无错误。未跑完整 `build`：本机缺少 AssimpLoader 构建产物，与本批改动无关 |
| 含 GCYR 专服配方注册冒烟 | 当时未运行。所需材料齐备时，无附属、仅 GTNN、仅 GTCA、两者同时安装四种组合预期依次为 0、1、5、7 条 |
| 实际生存制造、登月流程 | 不在本批范围，未验证 |

## 6. 注册顺序

[Forge](../forge/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/AstraGTAddon.java) 通过 `LunarRecipes.register` 注册主线，[NeoForge](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/AstraGTAddon.java) 通过 `LunarSystems.addRecipes` 接入。两端随后都调用 `LunarIndustrialRecipes.register` 注册替代路线。验证可选路线时，检查附属缺席时基础配方能否使用。
