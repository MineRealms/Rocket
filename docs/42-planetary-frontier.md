# 行星文明与生态路线图

原始生态审计日期为 2026-12-12。下表按两版源码和生成资源列出当前入口，实测范围见文末。飞行入口见[远征航图](53-planet-expeditions.md)。

## 内容与进度

| 阶段 | 目的地 | 计划 | 当前实现与入口 |
| --- | --- | --- | --- |
| P0 | 火星 | 大型地下城市、原住民势力、机械守卫、贸易网络 | [赤穹城](mars-city-redvault.md)有四个行会、巡守机、贸易印记及跨站陶币采购。[地下农业](planetary-frontier.md)可选接入 GTMFO |
| P0 | 水星 | 高温机械文明、自动化采矿遗迹、失控采矿机械 | [巡日调度台与自动分选矿场](mercury-frontier.md)提供书记机交易、掘进机复位和高温自动分选。原料由玩家或物流系统送入 |
| P0 | 比邻星 b | 完整食物链、外星森林、智慧文明、永夜生态 | [垂帷木森林与两处聚落](proxima-frontier.md)接入授粉、食草、捕食、林木再生与暗侧菌类贸易 |
| P1 | 月球 | 大型远古都市、神秘地下城、外星研究所 | [弦月古都、月髓鸣廊、月面异星研究所](lunar-resonance.md)分别提供街区复联、联动音叉谜题、月面植物分析。三座遗址有独立定位 ID，共用一个分布网格 |
| P1 | 金星 | 地下宗教城市、文明派系、更多邪术生物 | [琉璃圣城](venus-glaze-city.md)含两派誓殿、双誓圣坛和地热釉窑。烬眼谕灵和鸣骸爬兽也出现在天然洞穴。深井探针接入[原有井室](venus-wells.md) |
| P1 | 太空 | 废弃空间站、漂流残骸、失控机器人、异常生命体 | [漂流维修站](orbital-salvage.md)由站主主动接驳。断翼与破损货舱接驳后为固定方块。失控巡防机和失联维修机复用原有实体，日冕水母为新实体 |
| P2 | 木卫二 | 冰层下海洋、深海生物、水下文明 | 两版均可经 ZPM 航图进入，有冰震、地质采样、冰下海洋、海底装饰和玻璃聚落。 [环境与存档](planet-weather.md) · [NeoForge 注册入口](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/frontier/europa/Europa.java) · [聚落结构集](../neoforge/src/main/resources/data/immersiveastra/worldgen/structure_set/europa_glass_colony.json) |
| P2 | 土卫六 | 甲烷湖泊、有机生命、异星化工文明 | 两版均可经 UV 航图进入，有甲烷天气、喷口和采样。低温化工师在甲烷洼地交易并接待使团。 [采样与天气](planet-weather.md) · [行星工业](57-planet-industries.md) · [使团与贸易](npc-ecology-and-envoys.md) |

存档升级后，月球和金星的四处新遗址只在新生成区块中放置。已完工且静止的普通轨道站可使用寻迹仪。每站接驳一次，启动前请留出甲板南侧空间。站主须在核心八格内，主手持仪器，潜行对空右击。两侧中继器分别需要一块铜板和一支红石火把。废站无法供氧。

## 野外生态缺口

原审计的 41 种地外生物及 NPC 中，13 种接入常规自然刷怪表。下表按两版群系和刷怪配置列出 27 个去重 ID，含火星晶体虫、比邻星 b 两种洞穴居民、木卫二两种水生怪物和外圈九种生物。刷怪蛋、结构居民、事件生成、掘进机状态和独立文明子模组职业皮肤均不计入。完整包统计见[星际使团和外星生态](npc-ecology-and-envoys.md#双版本测试)。

| 世界 | 常规自然生成 | 数量 | 其他出现方式示例 |
| --- | --- | ---: | --- |
| 月球 | 补缝机 | 1 | 古都、研究所和地下城放置已有守卫与检修机 |
| 火星 | 盐壳虫、晶体虫、冰原驮兽 | 3 | 泵站仍有惊动事件，地窖仍有亲幼群体，行会职员和巡守机随城市生成 |
| 金星 | 硫翼掠兽、烬眼谕灵、鸣骸爬兽 | 3 | 圣城安排誓殿见证者和四只驻守异兽，深井有独立遭遇 |
| 水星 | 碎岩甲虫、裂隙岩蛛 | 2 | 书记机与掘进机随设施生成 |
| 比邻星 b | 红光掠虫、苔背兽、冰膜伏兽、夜帷鹿、日冠蜥、蚁人斥候、蕈人卫士 | 7 | 两种聚落安排育种师或引路人 |
| 木卫二 | 巨型磷虾、超级水母 | 2 | 水母居民和领袖随玻璃聚落出现。 [Forge 群系](../forge/src/main/resources/data/immersiveastra/worldgen/biome/europa.json) · [生成用例](../forge/src/main/java/cn/minerealms/ImmersiveAstra/frontier/europa/EuropaGameTests.java) · [NeoForge 群系](../neoforge/src/main/resources/data/immersiveastra/worldgen/biome/europa.json) · [生成用例](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/frontier/europa/EuropaGameTests.java) |
| 土卫六 | 甲烷食苔兽、低温化工师 | 2 | 食苔兽出现于洼地和砂丘，化工师限洼地。 [Forge 配置](../forge/src/main/resources/data/immersiveastra/forge/biome_modifier/outer_artisan.json) · [NeoForge 配置](../neoforge/src/main/resources/data/immersiveastra/neoforge/biome_modifier/outer_artisan.json) |
| 木卫一、木卫三、土卫二 | 硫壳虫、冰隙寄生蛭、遗弃采冰机、喷泉滤食虫 | 4 | 木卫三有两种，另两颗卫星各一种 |
| 冥王星、巴纳德 C、谷神星 | 休眠探测器、渗液孢体、盐滩拾荒虫 | 3 | 各地交互见[野外遭遇](npc-ecology-and-envoys.md#新的野外遭遇) |
| 轨道 | 无 | 0 | 完成接驳后生成维修机、巡防机和日冕水母。玩家站内不随机刷出这些遭遇 |

月球的补缝机需要露天月岩、月海风化层或月沙。火星盐壳虫出现在露天峡谷和荒地的火星岩上，和平难度不生成。冰原驮兽只在极冠的雪块或火星岩上形成小群。金星两种新异兽限制在有顶、亮度不超过 7 的当地地下群系。刷怪还受服务器规则、原版种群上限、附近同类数量及玩家位置影响。结构中已有生物继续使用各自的驻地逻辑。

月面和火星仍缺独立的月尘环境生物及火星极冠食物链。矿场的自动化终点为分选。轨道残骸没有自由漂移动力学。木卫二待对照两版新区块的冰层、海底植被、自然刷怪和聚落居民交互。

## 32× 生物图鉴与 Blender 对照

![六组同机位对照](validation/fauna32/picks.jpg)

| Blender 帧 | 图版 | 收录 |
| ---: | --- | --- |
| 1 | [月球](validation/fauna32/luna.jpg) | 5 组 |
| 2 | [火星](validation/fauna32/mars.jpg) | 12 组 |
| 3 | [金星](validation/fauna32/venus.jpg) | 10 组 |
| 4 | [水星](validation/fauna32/mercury.jpg) | 4 种、5 组，含掘进机修复前后 |
| 5 | [比邻星 b](validation/fauna32/proxima.jpg) | 7 组 |
| 6 | [伙计、领主与反叛者](validation/fauna32/bandfolk.jpg) | 独立文明子模组 6 张皮肤 |
| 7 | [金星与轨道新生物](validation/fauna32/new.jpg) | 三种新实体的正背面 |

[打开 Blender 工程](../art/fauna32/Astra-Fauna-AB.blend)。时间轴第 1～6 帧左侧为旧皮肤，右侧为新版。第 7 帧只有新模型。各组共享几何、姿态、投影和光照，独立调整取景比例。图片由真实 Java 方块坐标和 UV 离线渲染，未包含游戏内装备、动态粒子或着色器效果。

这里的 32× 指每方块 32 像素。模型 UV 坐标保持原值，像素图集宽高各加倍，尺寸包括 64×64、128×128、256×128 和 256×256。模型、动画和存档 ID 沿用原设置。旧版图集和重建步骤见[美术工程说明](../art/fauna32/README.md)。


## 2026-12-12 原始验证

2026-12-12 使用 Forge 1.20.1 专服，在两个新建测试世界分别启用和禁用 GTMFO 0.0.9，结果均为 62/62。覆盖四个新结构的群系与模板接入、鸣廊联动、派系见证、地热窑、探针、废站接驳与进度重载。启动重复测试时使用独立工作目录，避免旧实体与模板新实体叠加。两份正式 JAR 均已检查，主包含 42 张实体图，文明子模组含 6 张。

当时未启动客户端验证着色器、游戏内光照或完整多人流程。自然生成表检查也无法推算实地遇见频率。

## 月坑生成复核

GCYR 的月海与月原旧月坑使用 Minecraft 晶洞特性，月原配置可遍历相对中心 -23 至 +24 格，并将中心继续水平偏移至多 7 格。超出当前世界生成区块的安全范围时，世界直接拒绝写入。这会截断坑形并在表层下留下大空腔。无 GTMFO 的 Forge 对照使用种子 `45795021536`，在月原样例的 65,536 个地表列记录到 4,100 条 `gcyr:lunar_plains_crater` 远区块写入，包括区块 `(-5, -7)` 的方块 `(-80, 161, -98)`。旧复现日志为 `baseline-final.log`。

Forge 已用基于种子的局部生成器替换这两种晶洞。同种子历史专服的月原、月海样例均保留真实的浅坑与凸缘，月原对照未出现上述远区块错误，缺少 GCYR 的独立启动也通过。NeoForge 现复用同一生成器和仅在加载 GCYR 时启用的群系替换。每个区块只修整自己的天然月面列，相邻区块从同一随机参数还原同一个坑。既有月面区块沿用已保存地形。 [共享生成器](../common/src/main/java/cn/minerealms/ImmersiveAstra/gcyr/worldgen/LunarCraterFeature.java) · [双端群系复查入口](../tools/server_fixtures/docking/java/audit/CatalogAudit.java)

2026-12-20，Forge 47.4.29 开发服用种子 `988720` 在两个全新存档做了[同种子对照](../tools/server_fixtures/docking/README.md#小岩体与月面补充检查)。每个存档各取两片 8×8 区块，起点分别为月海 `(317, -539)` 和含月原的 `(696, 600)`。保留旧晶洞时记录到 223 条 `gcyr:lunar_plains_crater` 远区块写入错误，样例为 `(11184, 153, 9587)`。启用本地列生成后两个样区合计为 0 条。月海与混合样区分别有 801 和 7,094 列地表高度变化。旧档已生成区块无需重写。本次未覆盖 NeoForge 的同种子地形对照。

复查新组合时用相同种子和没有 GCYR 月球区块的测试存档，分别生成月心原点周围的 16×16 区块和以 `(-512, 256)` 为中心的月海对照。核对新坑跨区块连续、月面装饰与采矿仍存在、日志没有这两个旧 placed feature 的远区块写入。NeoForge 的新接入需用当前游戏组合跑以上样本，Forge 的历史旧版结果保留各自的日期与覆盖范围。
