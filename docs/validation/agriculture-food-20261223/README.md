# 农业与食物兼容验证

日期：2026-12-23 至 2026-12-24

范围：ROCKET 的 Forge 1.20.1、NeoForge 1.21.1 农业、食物、NPC 饮食、Farmer's Delight、GTMFO、Diet、SoL 和 Serene Seasons 接口。

## 结果

| 检查 | 结果 | 说明 |
| --- | --- | --- |
| 静态资源一致性 | 通过 | `py tools/food_compatibility.py`；79 个资源、12 个已分类食物和 1 个明确未分类历史物品、9 个全年作物、每个加载器 4 个 FD 配方和 11 条受守卫的 GTMFO 路线 |
| 双端构建 | 通过 | Forge、NeoForge 主模组和文明附属均已构建；NeoForge 主模组完整 `build` 检查通过 |
| Forge 混装 GameTest | 通过 | `24/24`；Farmer's Delight 1.20.1-1.3.2、GTMFO 0.0.9、Diet 2.1.1、Serene Seasons、SoL Onion、Quality Food 及其依赖同时加载；包含真实品质用例和六项居民生产、交易、承诺回归，正常保存停服 |
| Forge 无可选食物模组 GameTest | 通过 | `24/24`；没有 FD、GTMFO、Diet、SoL 时，IA 基础农业和独立配方仍可用，可选配方不残留；六项居民生产、交易、承诺整合回归也通过，正常保存停服 |
| NeoForge 混装 GameTest | 通过 | `20/20`，完整 GCYR 目录 `ready`、14 个环境绑定；真实 Mars 维度和环境绑定均为硬断言，正常保存停服。FD 用例检查配方匹配、成品、碗容器、配方时长为 200 tick、砧板刀具和错误工具拒绝，没有实际运行 NeoForge 烹饪锅 200 tick |
| NeoForge 无可选食物模组 GameTest | 通过 | `20/20`；FD 配方缺席检查、基础农业与共用饮食接口通过，GCYR 目录 `ready`、14 个环境绑定，正常保存停服 |
| Quality Food 用例 | 通过 | 使用真实嵌套品质 NBT，并通过其 `getQuality(...).level()` 验证三级面包识别及一、二级食物转移保留；没有用旧通用 NBT 用例代替品质接口验证 |
| Forge 实际专用服 | 通过 | 服务器正常启动，加载 Diet、FD、GTMFO、SoL 和 Serene Seasons；Rosetta 探针识别 13 个可食物、9 个全年作物、4 个 FD 配方和 11 个 GTMFO 配方 |
| Forge 保存后重启读取 | 通过 | 新进程中 `waterStored=375`、`mealHistory=8`、携带真实种子、切板切片 `2`；FD 输出为炖菜 `1`、夹饼 `2`、果脯 `2`；GTMFO 输出为切片 `3`、熟盐薯 `1`、炖菜 `2`、果脯 `4`、夹饼 `2`、夜面包 `1` |
| Forge GTMFO 五条温室路线 | 通过 | 五座原生温室结构形成，分别消耗真实种植物、2000 mB 水和电，获得灯笼果、盐薯、暮光莓、霜灯菌和尘根；实际产物与耗能见下节 |
| Forge 真实玩家进食 | 通过 | 灯笼果炖菜完成正常进食，饥饿值、碗余物、GTMFO / Diet 玩家营养和 SoL Onion 食物记录均已检查，具体数值见下节 |
| 客户端画面 | Forge 已实机生成 | Forge 客户端实际进入隔离测试世界，完成真实玩家进食并生成截图，见下节；NeoForge 新接入的三种聚落作物与种植床尚无客户端实机画面验收 |

## 真实玩家进食

在隔离的单玩家 Forge QA 世界中，将饥饿值和三套食物跟踪记录清零，再通过正常物品使用完成一份灯笼果炖菜的进食。

| 检查 | 实测结果 |
| --- | --- |
| 饥饿与余物 | 饥饿值 `0 → 9`；返还 `1` 个碗 |
| GTMFO | `fruit=1`、`vegetable=1`，其余组为 `0` |
| Diet | `fruits=0.075`、`vegetables=0.075`，其余组为 `0` |
| SoL Onion | `trackCount=1`、`diversity=2.25` |

测试配置中的 GTMFO 营养功能默认关闭。QA 只在内存中临时启用，检查后恢复原开关、跟踪记录和玩家状态，没有改写整合包配置。本次验证食物识别与记录，没有验证三套模组的奖励叠加；SoL Carrot 未安装，接口未实测。数值记录见 [player-eating.json](player-eating.json)。

![Forge 真实玩家食物兼容验证](food-compatibility.png)

## 温室实际生产

在同一隔离客户端世界中，使用 GTMFO 原生 7×7×9 温室、MV 能源仓和真实输入输出部件运行五条配方。QA 供电只向能源容器补充电量，没有改写进度或产物；每座温室投入一个种植物和 2000 mB 水。

| 电路 | 最终产物 | 实际耗电 EU |
| --- | --- | --- |
| 4 | 灯笼果种子 1、灯笼果 6 | 241680 |
| 5 | 盐薯 7 | 285840 |
| 6 | 暮光莓 7 | 242040 |
| 7 | 霜灯菌 7 | 285720 |
| 8 | 尘根种子 1、尘根 6 | 289560 |

五座温室最终均耗尽投入的水和种植物，保留电路，停止于空闲状态。此次 `naturalLighting=false`，GTMFO 原生随机进度检查使配方耗时和耗电高于持续获得自然光时的标称值；表中是本次实际消耗，不能作为固定配方耗能。最终统一检查发生在第 2652 tick，并非各配方的准确完成时间。记录见 [greenhouse-production.json](greenhouse-production.json)。

## 修复记录

- NeoForge 版 Farmer's Delight 的水稻方块注册名是 `farmersdelight:rice`，兼容排除标签现在同时接受 `rice` 和旧版可能存在的 `rice_crop`。
- NeoForge Farmer's Delight 烹饪锅的替代材料使用 `neoforge:compound` 对象，不再使用旧版数组写法；配方会在没有 FD 时由条件过滤掉。
- Mars 回归测试要求存在真实的 `gcyr:mars` 服务端维度，NeoForge 还要求完整提供器环境绑定，缺失即失败，不再跳过。严格混装重跑已通过；Forge 实际服务器也已加载并保存 `gcyr:mars`。
- Quality Food 用例改用 `{quality_food:{quality:N}}`，安装模组时反射调用 `getQuality(...).level()`；模组缺席时保留通用元数据保护检查。实际混装已通过；旧专用服重启记录只证明通用物品数据保存，不能代替真实品质等级的跨重启验证。
- Forge 隔离运行器会把嵌套的 Diet / SpectreLib 等 Jar-in-Jar 依赖重映射到临时目录，避免测试启动时的 `NoSuchMethodError`。
- 与远端居民交易更新整合时，把生产资格检查接入真实食谱，保留实物付款、承诺交付和市场暂停逻辑；六项整合回归覆盖生产、交换、交付、市场暂停、付费制作和非小麦延时备餐。其中付费制作同时检查付款腾槽、原料消耗腾槽，以及收款空间不足时拒绝成交。
- 新增回归实际发现并修复了混装时食谱搜索漏掉面包、缺粮双方反选供餐方、把成品容量误算为共同备餐，以及付款前后容量检查不一致的问题。最终结果以修复后的整合测试为准。
- 承诺备餐不再用小麦数量替代当前食谱判断。新增海带烘干用例检查独处完成真实耗时与燃料消耗，再交付已承诺的成品。测试种子箱每次布置时清空，避免复用世界的高处旧库存污染“无种子不得收割”断言。

## 验证组合

Forge 混装使用的依赖版本：Farmer's Delight `1.20.1-1.3.2`、GTMFO `0.0.9`、Diet `2.1.1`、Serene Seasons `9.1.0.2`、SoL Onion `1.4.5`、Quality Food `2.4.3`，以及各自的必需库。SoL Carrot 未安装，没有接口实测结果。

NeoForge 本轮的可选食物模组运行组合仅包含 Farmer's Delight `1.21.1-1.3.4`，严格 GameTest 已通过；GTMFO、Diet 和 SoL 的接口未在 NeoForge 实测，不能沿用 Forge 结论。

六项居民生产、交易和承诺整合回归只在 Forge 运行；NeoForge 用例覆盖共用的食物、厨房、水培和农务接口，不能据此推定 Forge 最新居民社会系统已完整移植。

## 日志与验收限制

- NeoForge 专用服输出 LowDragLib 扫描客户端类的 `RuntimeDistCleaner` 错误；最终严格混装运行继续完成全部 20 项测试并正常保存停服。该依赖日志问题仍存在，不能称为无错误日志。
- 早期 NeoForge GameTest 平坦世界夹具缺少 IA 空间和 GCYR 轨道维度，造成提供器目录不可用。夹具现从实际维度资源补齐，最终混装运行目录已 `ready`，火星测试不再跳过；生产环境目录校验没有放宽。
- Forge/GTMFO 现有整合包会输出重复配方、缺少可选材料和客户端类扫描警告；农业探针和实际产物检查均通过，未发现本轮新增的食物配方错误。
- Forge 客户端退出时各维度已保存，随后 `ServerStoppedEvent` 出现 `NoClassDefFoundError: BeltNavigation`。当时另一次普通构建清理了同项目 QA 类输出；这是本次验收工具并发问题，不能记为无错误退出。后续 QA 使用独立 Gradle 项目缓存，并避免在客户端运行时启动同项目普通构建。
- 一次被中断的 NeoForge 启动留下了全为空字节的 QA `local/kubejs/dev.json`，后续启动因此失败。损坏配置已隔离并重新生成；运行器同时检查本次日志中全部 20 项通过的标记，防止加载失败但 Gradle 返回成功造成误报。

## 复现命令

静态检查：

```powershell
py tools/food_compatibility.py
```

Forge 运行入口（混装目录由测试者提供）：

```powershell
cd forge
.\gradlew.bat -I gradle/food-test.gradle :runGameTestServer --project-cache-dir .gradle/food-qa --no-configuration-cache -PdevThief=false -PdevShaders=false -PgameTestInstance=mixed-food "-PfoodModsDir=<测试依赖目录>"
```

NeoForge 在对应版本的 GCYR 开发检出目录运行，需要已构建的 NeoForge IA jar 和 civilization jar：

```powershell
.\gradlew.bat -I "<IA仓库>/neoforge/food-test.gradle" :1.21.1-neoforge:runFoodTest --project-cache-dir .gradle/food-qa --no-configuration-cache "-PfoodQaRepository=<IA仓库>" -PgameTestInstance=mixed-food "-PfoodModsDir=<测试依赖目录>"
```

NeoForge 混装目录本轮只放 Farmer's Delight 测试 jar；省略 `foodModsDir` 则验证缺席路径。运行器要求本次日志包含全部 20 项通过标记，加载失败不会仅凭 Gradle 退出码计为通过。
