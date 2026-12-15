# 独立格雷武器模块 · 兼容调查与玩法草案

2026-12-15，基于 IA 69c9e9c。本文保留分包决策和候选玩法。已落地的档位、装备和构建说明见[格雷武库首版](../armory/README.md)。配套阅读 [IA 远征装备](62-expedition-equipment.md)、[主带灾害](64-belt-hazards.md) 和 [太空事件与轨道支援](65-orbital-events.md)。

## 先定边界

格雷武库的 mod ID 为 `mrarmory`。和 IA 同仓维护，单独构建、单独下载。除 Minecraft 和对应加载器，唯一直接必需的模组为 GTCEu Modern。GTCEu 自身的必需前置照常安装。本地 Forge 7.5.3 的 mods.toml 还声明了 ldlib 与 configuration。没有 IA、匠魂、Pollution 或任何魔法模组时，所有基础装备和四款光剑都应可取得。

| 安装组合 | 应有体验 |
| --- | --- |
| GTCEu + 武库 | 地面生存可完成全部基础研究。近战、热兵器、激光、机关、练习假人和装备状态界面全部可用 |
| IA + 原有前置 | 主带有灾害、预警、避险、修补和救援。保留所有已有 IA 装备，灾害不要求武库 |
| GTCEu + 武库 + IA，缺 GCYR | 地面装备保留。IA 自有的主带灾害与救援按 IA 现有环境运行。武库不启用太空系统 |
| GTCEu + 武库 + GCYR，缺 IA | 只提供武库地面内容，GCYR 独立运行。没有 IA 船籍、站点和遭遇接口 |
| GTCEu + 武库 + IA + GCYR | 启用武库太空系统，开放轨道事件、失重表现、船上值守终端和灾害联动。具体事件仍需完成对应进度 |
| 追加 Gregic Tinkering 或魔法 | 提供工具、外观和研究支线。即使全装也不替代 GCYR 与 IA 的双模组条件 |

原有 IA 武器继续由 IA 注册，避免地图、任务和脚本丢失旧 ID。GTCEu 的 `gtceu:nano_saber` 和配置独立保留。本地 7.5.3 包含 NanoSaberBehavior 及开关配置。新光剑不要求先做纳米剑，也不覆盖它的配方。独立装包时，研究样件只取自 GTCEu、原版和武库本身。

## 调查结果和证据

| 项目 | 证据 | 建议 |
| --- | --- | --- |
| GTCEu | [GT 电压表](https://github.com/GregTechCEu/GregTech-Modern/blob/1.20.1/src/main/java/com/gregtechceu/gtceu/api/GTValues.java)。当前开发基线为 Forge 1.20.1 的 7.5.3 和 [NeoForge 1.21.1 的 7.5.2 开发构建](../neoforge/versions/1.21.1-neoforge/gradle.properties) | 共享进度和道具规则。GT 配方、电量接口、客户端渲染按加载器适配。LuV 起新核心成品走装配线 |
| 匠魂 | [Tinkers’ Construct](https://www.curseforge.com/minecraft/mc-mods/tinkers-construct) 及 Mantle 是 Gregic Tinkering 的前置。[数据包文档](https://slimeknights.github.io/docs/)提供材料与强化说明 | 单独发现 `tconstruct` 不足以启用 Gregic Tinkering 兼容 |
| **Gregic Tinkering** | 指定的 GT 与匠魂工具联动。[1.3.0 发布页](https://modrinth.com/mod/gregic-tinkering/version/E1iCVNB7)及[源码](https://github.com/SwardGames/GregicTinkering)。模组 ID 为 `gregic_tinkering` | 先支持 Forge 1.20.1，按工具标签和实际能力接入。GregTech-Construct 不在本次兼容目标内 |
| NeoForge 1.21.1 | [Gregic Tinkering 项目页](https://modrinth.com/mod/gregic-tinkering/)当前列出 Forge 1.20.1，未确认 1.21.1 构建 | 保留双版武库核心。NeoForge 暂停这一适配，即使有第三方匠魂移植也不冒充联动已就绪 |
| Pollution | Forge 1.20.1 本地包 mod ID 为 `pollution`。其必需模组包括 GTCEu、TC4R、星辉、Curios、TerraBlender。NeoForge 有[本地联测记录](audit/1.21/13-local-ports.md)，源码在 Pollution 仓库 cdbdd69 | 用真实注册项判断。核心只知可选配方与效果。禁止把 Pollution 的前置链带进纯 GT 包 |
| 现有其他联动 | Forge 开发包包含 GTCA、GTNN、TC4R、星辉、植物魔法、禁忌魔法、污秽魔法和神秘工匠。已核对本地包名及模组 ID | `thaumictinkerer` 是神秘工匠，与匠魂 `tconstruct` 分开判断。各附属单独开关。JEI、KubeJS、AssimpLoader 均可缺席 |

本次已按 Modrinth 发布元数据校验 1.3.0 jar 的 SHA-512，并在内存中读取 META-INF/mods.toml 和标签目录。声明下限为 Forge 47、Minecraft 1.20.1、GTCEu 7.5.0、Tinkers’ Construct 3.11.2.166、Mantle 1.11.104。Ad Astra 是可选项。本地 Forge 环境中的 GTCEu 为 7.5.3，满足其声明下限。未安装或启动匠魂组合，不能由版本范围推断运行结果。IA 的[本地扩展报告](audit/1.21/13-local-ports.md)只覆盖既有组合。

## 每级增加一种选择

下表的单装内容包括地面战斗与基地机关。凡涉及 IA 飞船、空间站、主带或轨道事件的附加玩法，均遵守上面的 GCYR 与 IA 双模组条件，包括四款光剑的太空效果。地面爆弹和虚构弹道事件另见[扩展清单](65-orbital-events.md)。

下表为游戏内提案。主线沿用 HV 到 UV 的范围，LV 和 MV 只提供过渡品。ULV 不额外设一套专属装备，UHV 延后。先把差异做进动作、状态和遇敌选择，避免复制成同一件物品的八档属性。

| 等级 | 冷兵器或近战 | 热兵器与能量类 | 机关与随身道具 | 对应 GT 进度 |
| --- | --- | --- | --- | --- |
| LV | 工坊短剑，格挡积攒专注 | 暂无 | 木制演练假人，记录最近一次伤害与来源 | 基础加工、钢制品 |
| MV | 矿工长柄锤，对岩壳类怪物有独立动作 | 铆星手炮，单次动作后需要恢复 | 机械警铃，敌对生物进入区域时提示 | 铝材、MV 电路、组装机 |
| HV | 守望短杖，满专注时抵消一次击退 | 边境手枪、巡矿步枪，分别偏向短动作和连续作战 | 值守机关台、识别卡。单机可保护基地，默认不影响玩家 | 不锈钢、HV 传感器、聚乙烯 |
| EV | 霞光剑，首款光剑 | 光束手枪，短闪与冷却形成节奏 | 棱镜机关，消耗电量给可见敌怪上短时标记 | 钛、EV 电路、精密光学件 |
| IV | 恒星剑与蚀影剑，分别走续航和特化路线 | 电弧卡宾枪、脉冲激光器，分别主打状态与单体伤害 | 联动值守台，显示队伍状态和授权区域。IA 开放舱内模式 | 钨钢、IV 扫描、传感器和电力管理 |
| LuV | 日冕剑，手持光剑最高款 | 光谱投射器，可在两类游戏效果间切换 | 巡检机座，支持无人值守的基地警戒。IA 可选接入外勤提示 | 镀铑钯、LuV 超导材料、装配线 |
| ZPM | 潮汐权杖，短时稳定领域 | 极光投射器，让带有幻影标签的怪物短暂显形 | 队伍共鸣台，同类领域不叠加 | 硅岩合金、研究与装配线 |
| UV | 星环棱镜，在团队护幕和异常稳定之间选择 | 星环投影器，支持协同事件 | 区域稳定场与搜救记录盒。IA 开放主带救援任务 | Darmstadtium、UV 电路、研究站与装配线 |

各级材料是工业主题，完整配方还需校验 GT 单装可达性。GTCA、GTNN 只提供替代加工或额外材料外观。玩家首次制造不依赖 IA 的行星样品。旧版 IA 已存在同名或相近物品时，正式注册前改新道具名称，避免 JEI 两项难以区分。

## 手持光剑只做四款

已确认 EV 一款、IV 两款、LuV 一款，基础伤害仅 10 和 20 点。以下分配为建议。1 颗红心为 2 点生命值。以无甲、无额外状态、普通满蓄力命中为标尺，包含玩家基础伤害，避免 MC 再叠加一份普通攻击。

| 款式 | 电压 | 基础伤害 | 得失 | IA 与 GCYR 同装效果 |
| --- | --- | ---: | --- | --- |
| 霞光 | EV | 10 点 / 5 心 | 容易取得，低待机消耗 | 舱外服显示剩余电量 |
| 恒星 | IV 基础 | 10 点 / 5 心 | 单次耗电最低、连续动作稳定。防御取消动作恢复更快 | 失重时减小自身动作漂移 |
| 蚀影 | IV 特化 | 20 点 / 10 心 | 爆发较强，连续动作会提前进入冷却 | 识别主带异常生物的免疫提示 |
| 日冕 | LuV | 20 点 / 10 心 | 更长有效工作时间，可把一次主动效果换成短暂的队伍稳定 | 与队友共享当前异常状态提示 |

- 光剑免疫与普通激光免疫用两个独立实体类型标签。提议让 IA 裂隙浮游体进入光剑免疫表，另用原版烈焰人验证纯 GT 包的免疫反馈。玩家和普通 Boss 不做整类硬编码。可由整合包覆盖。
- 完全免疫的命中不造成光剑伤害、附加效果或击退，不触发吸血或任务计数。出现一次简短图标和音效，避免每 tick 刷屏。免疫只作用于对应来源，其他装备和非战斗路线仍可完成遭遇。
- 断电后收束光刃，只剩普通手持状态。受电装备各自结算电量。不得耗尽 IA 生命保障储备。地面演练假人展示基础值和最终值，防止附属、手持属性和自定义伤害重复计算。
- ZPM、UV 解锁新玩法，不再增加第五把光剑。匠魂、Pollution 和 IA 也不额外注册第五款，专精不引入第三档基础伤害。

## 可选联动

- **Gregic Tinkering**。工具联动只检查本模块及其必要前置。先按发布包已有的 `gtceu:tools/crafting_files`、`forge:tools/wrenches` 等物品标签做工坊任务兼容，实际扣费和耐久交给工具所属模组。验证模拟操作、取消和批量加工时只扣一次。武库不复制工具、不重复注册同名 GT 材料。装配线仍保留纯 GT 路线。
- **真空环境**。[作者说明](https://www.curseforge.com/minecraft/mc-mods/gregic-tinkering)列出 `gregic_tinkering:no_air` 维度类型标签，影响依赖空气的动力工具。仅在太空联动开启且确认维度类型专用于真空时追加标签，不能全局覆盖原标签。主带维度类型见 [asteroid_belt.json](../forge/src/main/resources/data/immersiveastra/dimension/asteroid_belt.json)。供氧舱与舱外可能共处同一维度，维度标签无法表达舱内差异，局部供氧适配保留为待验证项。
- **Pollution**。本地两版 AstralIntegrationRecipes 都把 `astral_lens_basic` 和 `astral_resonance_coil` 放在 HV。NeoForge 的 StarstreamRecipes 把 `astral_lens_advanced` 放在 LuV。HV 可以囤料，EV 才开放星辉外观与异常读数。LuV 高级透镜仅在注册和配方都可用时提供仪表专精。Forge 高级透镜还要单独确认取得路线。
- **神秘与星辉**。神秘研究可解锁怪物相性注记，星辉可提供星座主题与观测记录。植物魔法可走生态标记路线。数据源各自检测，单独装神秘时不要求 Pollution。后续再评估神秘工匠、禁忌魔法、污秽魔法的独立支线。
- **IA 与 GCYR**。两者均加载且接口可用才开放武库太空玩法，详见[事件设计](65-orbital-events.md)。IA 主模组仍独立提供基础避险和维修。
- **联机**。机关按主人、已明确授权名单和可选团队关系运行。默认仅影响敌怪，友方和中立 NPC 不参加。玩家 PvP 遵守服务器设置。站点访问权不能自动变成修改机关权限。遥测和数字白板只读状态。

## 包和测试怎么拆

建议在仓库根目录增加独立的 armory 工程。共享源码放入 armory/common，平台入口分别放入 armory/forge 与 armory/neoforge。统一包名候选为 `cn.minerealms.armory`。采用 Stonecutter 版本矩阵。当前 [neoforge/addons](../neoforge/addons/build.gradle) 只配置了 NeoForge，单独往这里塞一个工程不能产出两版。

1. 核心只引用 MC、对应加载器、GTCEu 与自己的接口。不能把 IA 的 common 加进武库编译路径。双版均有普通模型回退。
2. IA 适配由可选桥接提供。桥接类在双方加载后才创建。配方、战利品和标签按平台条件加载。能用公开接口与数据解决的内容不加 Mixin。需要 Mixin 时先做目标模组、类与版本检查。
3. 服务端掌握能量、冷却、命中、状态与权限。权威判定需要比较最先遇到的世界方块、虚拟岩面、活动船体和实体。IA 未加载时根本不查询这些接口。皮肤和纯视觉效果留在客户端。
4. 首轮分别验证纯 GT 武库、仅加 IA、仅加 GCYR、同时加 IA 与 GCYR、只加基础匠魂和 Mantle、加完整 Gregic Tinkering 组合、加 Pollution 及其前置、完整联动包。均使用各模组自身的必要前置。缺发行包的组合标为待验证。卸除软依赖后重启副本，检查存档与 JEI。
5. 原型先验证四款光剑、一个普通近战、一件 HV 远程、一件激光道具、一台机关和练习假人。检查两端伤害档、免疫、断电、同伴误伤、舱壁遮挡与卸载停机。通过后再扩充内容。
