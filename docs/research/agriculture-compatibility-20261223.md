# 农业与食物兼容评估

> 本文记录修复前的基线审计，下面的缺口不代表当前工作区状态。后续授权实现及使用规则见 [农业与食物兼容](../food-compatibility.md)，具体运行证据见 [农业与食物兼容验证](../validation/agriculture-food-20261223/README.md)。

日期：2026-12-23。基线：ROCKET `main` / `d56b3059`，同时检查当前工作区。目标版本为 Forge 1.20.1 与 NeoForge 1.21.1。

本轮检查源码、生成模板、配方、标签、默认依赖、历史文档和相关模组接口，未修改玩法代码、配方或运行配置。没有启动 Minecraft、专用服或重新执行 GameTest。下文的确定问题是源码调用链或资源内容所能证明的问题；运行效果另列待验收。

## 结论

现有系统具备玩家种植、手动水培、基地灌溉、部分工业食品加工和 NPC 农务，但这些功能使用不同规则，尚未形成跨模组的种植、补水、收获、储存、加工、用餐完整链路。

- GTMFO 是接入最明确的一项：已有六条机器配方和三类营养标签。实际机器加工与进食后的营养变化，本轮未运行验证。
- 农夫乐事可以提供独立农业与厨房玩法，但 IA 火星作物不接受其沃土，也没有对应的砧板、烹饪锅配方。
- SoL Carrot / Onion 的标准玩家进食接口具备接入条件；Diet 需要单独补分类，不能复用 GTMFO 标签就算完成。
- NPC 日常用餐、急救进食和工业委托是不同路径。能处理生产订单，不表示能自主选择营养菜单。
- Forge 最近增加的居民农业与生活功能没有全部同步到 NeoForge。

## 当前功能

| 环节 | 已有实现 | 当前边界 |
| --- | --- | --- |
| 玩家种植 | 灯笼果、盐薯、月球及比邻星食材；部分其他星球作物 | 土壤与环境规则各自实现，缺少统一扩展入口 |
| 水培槽 | 四格储水；水桶、冰补水；成熟扣水；比较器读数 | 普通方块，没有流体输入能力，只支持 IA 火星作物 |
| 基地环境 | 氧气、温度、湿度检查；耕地灌溉 | 生长事件主要限制火星；不会补充水培槽储水 |
| 工业加工 | GTMFO 温室、切片机、多功能锅、料理组装机 | 六条指定配方，不是任意模组食物的自动转换 |
| 受雇农民 | 指定农田内收割成熟作物，扣种后补种 | 最大单层 9×9；原版耕地；成熟 `CropBlock`；产物掉地 |
| 自主聚落农业 | Forge 的人口配额、职业调节与本族作物 | 固定作物；种植不扣真实种子或土壤；不是玩家库存经济 |
| 日常厨房 | Forge 居民能用真实小麦和有效工作台配方制作面包 | 没有自主调用 FD 厨具或 GTMFO 菜单 |
| 居民吃饭 | 原版日常口粮与通用食物急救 | 日常、急救、玩家营养统计不互通 |

## 兼容范围

| 模组或组合 | 当前判断 | 具体内容 |
| --- | --- | --- |
| ROCKET + GTMFO | 部分实现 | 六条机器配方、三类标签；普通制作路线保留；可选模组缺席时跳过机器配方 |
| ROCKET + 农夫乐事 | 基础接口可共存，专用农业接入缺失 | IA 火星作物拒绝沃土；没有 IA 食材的 cutting / cooking 配方；粗分类标签不足以进入所有 FD 菜谱 |
| GTMFO + 农夫乐事 | GTMFO 已有部分桥接 | 本地 GTMFO 有十条带模组存在条件的砧板配方和部分共享食材标签；这些不包含 IA 食材 |
| ROCKET + SoL Carrot | 标准玩家进食接口具备条件 | 普通 FoodProperties 食物可由完成进食事件识别；仍受该模组黑名单和食物阈值配置影响；未做混装验证 |
| ROCKET + SoL Onion | 标准玩家进食接口具备条件 | 同样有完成进食事件；不代表 NPC 会获得多样性记录或奖励；未做混装验证 |
| ROCKET + Diet | 分类接入缺失 | 没有 diet:* 标签；自动配方推导只能补部分结果，不能覆盖 GT 机器链 |
| ROCKET + Serene Seasons | 缺少明确接入与验收 | ROCKET 没有季节作物标签或环境协调代码；GTMFO 自己的季节兼容不能覆盖 IA 作物 |
| FD 扩展、食物品质、其他农业模组 | 未验收 | 不能因普通物品能食用就推断特殊加工、品质、容器和 NPC 规则全部兼容 |

## 优先问题

### 1. 火星原生生长与环境检查冲突

`CavernCrop` 的肥沃判定允许盐泥上的作物在火星有顶洞穴中生长。随机生长随后调用 Forge / NeoForge 的作物生长事件；`HabitatEcology` 又要求火星位置存在可种植人工环境或氧气分配器，没有原生作物豁免。

因此，没有人工设备的天然火星洞穴能通过作物自己的判定，却被全局事件拒绝。文档描述的黑暗盐泥自然生长与这条实际调用链不一致。现有水培 GameTest 没有在真实火星洞穴中覆盖此分支。

证据：

- `forge/src/main/java/cn/minerealms/ImmersiveAstra/frontier/agriculture/CavernCrop.java:39`、`:58`。
- `forge/src/main/java/cn/minerealms/ImmersiveAstra/environment/HabitatEcology.java:57`、`:68`。
- `forge/src/main/java/cn/minerealms/ImmersiveAstra/environment/Habitats.java:34`、`:121`。
- NeoForge 的对应类具有相同规则。

### 2. 土壤兼容被具体方块判断限制

两端 `CavernCrop.mayPlaceOn` 仅接受 IA 水培槽、盐泥和原版 `Blocks.FARMLAND`；`canSurvive` 直接调用这一判定，肥沃判定再次使用具体方块判断。农夫乐事的 `rich_soil_farmland` 即使提供标准作物支持，也无法让这两种 IA 作物种活并生长。

反方向，`MartianAgriculture.Substrate.canSustainPlant` 只接受 `CavernCrop`，所以 IA 水培槽不能直接用来种农夫乐事或 GTMFO 普通作物。受雇农民又单独要求原版耕地，不能照料盐泥或水培槽上的本模组作物。

证据：两端 `frontier/agriculture/CavernCrop.java:31`、`:35`、`:39`；Forge `MartianAgriculture.java:66`；Forge `HandJobs.java:547`。FD 的土壤实现见 [RichSoilFarmlandBlock](https://github.com/vectorwing/FarmersDelight/blob/1.20/src/main/java/vectorwing/farmersdelight/common/block/RichSoilFarmlandBlock.java)。

### 3. 温室灌溉与水培槽未连通

水培槽的四格水只由右击水桶或冰增加，成熟一次扣一格。它不是方块实体，没有流体储罐或管道能力。`HabitatEcology.hydrate` 只处理 `FarmBlock`，不会补充水培槽。

这意味着人工温室持续有水、湿度正常，里面的水培槽仍可能在四轮成熟后停产。自动化需要明确选择管道供水、区域灌溉补水或其他规则，并核算消耗。

证据：两端 `frontier/agriculture/HydroponicBed.java`；Forge `CavernCrop.java:49`；`HabitatEcology.java:49`。

### 4. 日常用餐排除本模组和其他模组料理

Forge `NpcLife.staple` 只接受无 NBT 的八种原版食物：面包、胡萝卜、烤马铃薯、苹果、熟牛肉、熟鸡肉、熟猪排、熟鳕鱼。该规则同时控制日常吃饭、随身存粮统计、交换和部分私人贸易。

但急救路径 `NpcMedicine.safeFood` 接受有营养、没有有害食物效果的通用食物，并通过 `finishUsingItem` 处理进食与容器余物。因此应描述为“日常用餐兼容缺失，急救路径较通用”，不能概括成 NPC 完全不能吃模组食物。

GTMFO 的营养 tracker 和相关 SoL 玩家事件不会自动为 `Mob` 提供居民营养系统。NPC 若需要饮食多样性，应另行定义状态、选餐、消耗和存档规则。

证据：`forge/gradle/shared/NpcLife.java.template:92`、`:235`；`NpcMedicine.java.template:19`、`:72`；GTMFO `ForgeCommonEventListener.java:76`。

### 5. 营养分类不完整，多个系统并不共享统计

使用 JSON 解析器比对了两端 GTMFO 标签：均为三类、十二条分类成员、十种不同食物，内容无差异。

目前存在以下缺口：

- 只有 fruit / grain / vegetable，缺少逐食物营养配比。不是所有菜品都应该有全部五类，但应完整表达实际配料。
- 灯笼果炖菜和赤穹夹饼含水果原料，成品却没有 fruit 标签。
- 月球 `dustroot` 和聚落 `habitat_civic_ration` 等可食物没有相应 GTMFO 分类。
- GTMFO 的标签回退按配置统一给值，不会自动分析菜谱原料。它支持明确的 KubeJS 营养定义，但 ROCKET 没有提供对应的逐食物定义。
- Diet 使用自己的 `diet:[group name]` 标签。其 1.20.x 默认水果、蔬菜分类没有通用导入 ROCKET 已提供的 forge 标签。
- Diet 的配方推导读取标准结果与原料；GTRecipe 的标准结果方法返回空物品，不能靠它自动推导 GT 机器加工食品。

GTMFO 默认营养开关为关闭。它和 Diet、SoL 的统计、衰减与奖励互不等价；同时启用时，需要明确各自的奖励职责并检查生命属性叠加。

证据：两端 `data/gtmfo/tags/item[s]/nutrient`；本地 GTMFO `GTMFOConfigHolder.java:313`、`common/nutrient/NutrientDefinitionRegistry.java:234`；本地 GTCEu `api/recipe/GTRecipe.java:173`。外部规则见 [Diet 食物分类](https://github.com/illusivesoulworks/diet/wiki/Food-Classification)、[Diet 默认水果标签](https://github.com/illusivesoulworks/diet/blob/1.20.x/forge/src/generated/resources/data/diet/tags/items/fruits.json)、[Diet 推导器](https://github.com/illusivesoulworks/diet/blob/1.20.x/common/src/main/java/com/illusivesoulworks/diet/common/util/DietValueGenerator.java)。

### 6. 农民取种绕过通常的箱子访问规则

两端受雇农民在农田旁通过 `BandService.container` 直接扣协作箱种子，只要求箱子同维度、已加载、在允许距离内。该分支没有调用现有储物流程的箱锁、触达和可用性检查，也没有先走到箱子取种。

因此，农民可以从隔墙或后来加锁的协作箱继续扣种。它与其他搬运路径的访问规则不一致。现有农务测试把箱子放在作物旁，没有覆盖锁箱或远处箱子。

证据：Forge `forge/astra-civilization/src/main/java/cn/minerealms/astracivilization/bandfolk/HandJobs.java:525`、`:535`、`:558`；对照 `HandStorage.java:52`、`:119`。NeoForge `HandJobs.java:382` 有同类逻辑。

### 7. 聚落农业和厨房尚未按真实需求闭环

Forge `NpcFarm` 的农地数量按人口限额；可以直接生成准备好的土壤与幼苗，成熟后重置年龄并生成掉落，不扣种子、土壤、水和工具。村庄和外星居民使用固定作物列表，不会按仓库、营养或食谱选择任意模组作物。

这是一套聚落生态规则，不等同于守恒的玩家农业产线。现有生活厨房主要制作面包，虽然正确核对当前有效配方并扣真实小麦，但没有选菜、FD 厨具操作、GTMFO 菜单调度或食谱多样性规划。

证据：`forge/gradle/shared/NpcFarm.java.template:149`、`:238`；`NpcEconomy.java.template:51`；Forge `VillageFarming.java:14`、`AlienCrops.java:61`。

## 加载器与依赖边界

- 两端都有火星玩家农业、基地灌溉、受雇农务、通用食物急救以及 GTMFO 配方入口。
- 当前 NeoForge 没有 Forge 新增的 `AlienFarming`、`AlienCrops`、`VillageFarming`、`NpcFarm`、`NpcLife`、`NpcEconomy` 对等实现，不能把居民农业生活功能算作双端完整。
- 本次能对照的 GTMFO 是本地 MineRealms 分支 `ad291ad3` / 0.0.9 / Forge 1.20.1。没有匹配 NeoForge 1.21.1 的依赖运行证据，NeoForge 的 GTMFO 路径目前只能认定为已预留。
- ROCKET 默认 `forge/libs/bundle.json` 没有 GTMFO、农夫乐事、Diet 或 SoL；默认开发环境启动成功不能证明这些组合已验收。
- 本机其他整合包里的营养脚本不属于 ROCKET 默认内容，不能代替本模组的适配和验证。

## 验证状态

| 证据 | 能证明什么 | 不能证明什么 |
| --- | --- | --- |
| 本轮源码、模板和接口检查 | 上述固定土壤、白名单、环境冲突和访问路径存在 | 游戏中的表现、时序和性能 |
| 本轮 JSON 结构解析与两端比对 | GTMFO 三类标签合法可解析、成员一致 | 吃饭后的实际营养增量与同步 |
| 现有 AgricultureGameTests | 测试代码覆盖储水扣费、采收、配方注册和原料解析 | 本轮未重跑；不执行 GTMFO 机器，也不覆盖真实火星自然生长 |
| 现有 HandOccupationGameTests | 测试代码覆盖缺种、区域、成熟状态和扣种 | 锁箱、远程取种、FD 沃土与特殊作物 |
| 历史文档的有 / 无 GTMFO 62/62 | 旧版本曾执行指定范围测试 | 当前版本、全部混装、NeoForge 功能齐全 |

历史记录见 `docs/42-planetary-frontier.md:60`。标准玩家进食接口另参考 [SoL Carrot FoodTracker](https://github.com/Cazsius/Spice-of-Life-Carrot-Edition/blob/1.20/src/main/java/com/cazsius/solcarrot/tracking/FoodTracker.java)、[SoL Onion 事件](https://github.com/CreativeMD/Spice-of-Life-Onion/blob/1.20/src/main/java/team/creative/solonion/common/event/SOLOnionEvent.java)。

## 建议实施顺序

1. 修复火星原生作物与全局环境事件的冲突；补真实火星自然生长回归。
2. 统一农民取种与现有箱子访问规则，再确定作物、土壤、播种、收割和收纳的扩展接口。
3. 连通水培供水和收获入库；补 IA 食材到 FD 砧板、烹饪锅及所需原料标签。
4. 完整定义 IA 食物的 GTMFO / Diet 分类；明确 SoL 多样性与营养奖励如何组合。
5. 扩展 NPC 日常口粮和厨房流程，保持权限、实际扣料、容器余物及急救限制。
6. 分别验收基础 IA、IA + GTMFO、IA + FD、IA + GTMFO + FD + 指定多样性模组；验证连续种收加工用餐、缺水、缺种、锁箱、存档重载和营养变化，再补 NeoForge 功能对齐。
