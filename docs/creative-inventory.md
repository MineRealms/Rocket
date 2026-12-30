# IA 创造栏和两版物品对照

默认创造栏里，九个分类会尽量排在同一页。中文标签以「沉浸式航天 | 」开头，英文以「IA | 」开头。具体页码取决于安装的模组。如果整合包指定了完整的标签顺序，就按整合包的设置排列。

想直接试飞，先到「发射与推进」拿发射台和同型号的预加注套件。想在小行星带开自己的船，到「飞船与接驳」找同一等级的接驳控制站、核心和框架。遗迹、残骸和打捞件另放在「小行星带与打捞」。

| 创造栏 | 1.20.1 Forge | 1.21.1 NeoForge | 去哪里找 |
| --- | ---: | ---: | --- |
| 发射与推进 | 81 | 85 | LP 系列发射台、火箭级段、干套件与预加注套件、引擎、姿控喷口 |
| 空间站与轨道工业 | 91 | 101 | 站体、舷窗、气密门、照明、工业舱、轨道魔法设施 |
| 飞船与接驳 | 49 | 49 | 舰体、驾驶装置、接驳控制站、船坞 |
| 遥测、货运与电梯 | 83 | 83 | 控制台、信号网络、白板、货运接口、太空电梯 |
| 小行星带与打捞 | 50 | 50 | 星图、小行星带设施、打捞组件 |
| 行星岩层与建材 | 76 | 76 | 每组行星材料的前四种地表方块 |
| 行星工艺与样品 | 114 | 114 | 工作站、样品、加工品、流体容器 |
| 地外文明与聚落 | 103 | 101 | 聚落设施、当地建材和贸易用品 |
| 探索装备与生态 | 107 | 74 | 舱外装备、食物、种子、刷怪蛋 |
| **合计** | **754** | **733** | 每个可见 ID 只占一个分类，同时能在创造栏搜索中找到 |

数字来自 2026-12-20 的两份专服 CatalogAudit 导出，使用 Forge 47.4.29 和 NeoForge 21.1.262，未加入可选 TaCZ 及独立武库。它们统计的是 IA 物品 ID，方块物品也算在内。没有装对应联动时，目录会隐藏需要它的条目。创造栏里能拿到控制器，生存模式还要满足对应的配方和前置条件。

## 在 1.20.1 使用补齐的内容

- **任务控制中心**与已成型的发射台主控共用一个面。右键打开该发射台的面板。主控拆除、玩家离开或失去操作权限后，原面板会失效。组装机配方用一根数据棒和一个 HV 传感器，遥测站仍用两根数据棒。
- **预加注**可以在大型化学反应釜完成。P-01、L-10、C-20、H-40 支持化学推进，L-10 还有神秘和星辉各两种等级。将对应套件放入发射台输入总线后装配。也可以沿用干套件，在发射台现场加注。
- **月球着陆器**可以打包转移级与补给。在地球轨道做转移资格确认时，优先使用独立转移级和站内电力。使用套件里的转移级会在该套件上留下记录，不能再用它给第二个站做资格确认。到月球后仍可部署着陆器。
- **月样分析单元**由已取得载人资格的玩家在地球手持使用。背包里须有属于自己的有效月样，并留出存放分析数据的空间。
- **空间站材料**包括S-0 轨道站芯、轨道结构包、层压基板坯件和精密驱动组件。站芯可装成原来的部署套件，节点舱和货运舱可提交结构包，也保留散件施工。两种加工材料用于轨道工业配方。
- **巨型太空电梯**的地面和轨道主控保留固定 ID。生存制作仍要求 GT 开启 UHV 高阶内容。

## 两版的差异从哪里来

Forge 共注册 757 项，NeoForge 共注册 734 项。两版都隐藏旧地板 `s0_floor`。Forge 还保留旧存档用的 `example_block` 与 `example_item`，这两项不进创造栏。

两版共有 719 个可见 ID。Forge 另有 35 项，NeoForge 另有下表的 14 个独立控制器。注册差集表示物品身份差异，生存获取和功能覆盖按下方来源核对。睡袋、空间站重生锚与 `spring_tank_kit` 已在两版中分类。独立模组 `mrarmory` 的物品不计入本表。

| 用途 | Forge | NeoForge |
| --- | --- | --- |
| 4 种发射台 | 例如 `light_launch_pad` 直接对应 GT 主控 | 同名方块和 `gt_light_launch_pad` 主控分别注册 |
| 10 种空间站工业舱 | 例如 `station_hv_workshop` 直接对应 GT 主控 | 同名部署套件和 `station_hv_workshop_controller` 主控分别注册 |

这些 ID 延续原有存档语义。在 NeoForge 要手搭 GT 多方块时，请拿控制器。Forge 仍以原来的多方块和装配流程施工。两个加载器没有因此获得互相读取对方世界存档的能力。配方路径、投料和施工步骤也可能不同。

### Forge 独有条目的生存入口

| 条目 | 数量 | 源码核对 |
| --- | ---: | --- |
| 聚落作物 | 3 | 硫芥、棱晶谷和欧罗巴冰叶对应金星、水星及木卫二聚落的种植箱。 [种植条件](../forge/src/main/java/cn/minerealms/ImmersiveAstra/civilization/AlienCrops.java) |
| 木卫二 | 8 | 四项为刷怪蛋。盐卤珍珠、魔力凝胶和重力护障分别与磷虾、水母和聚落领袖的掉落关联。钢化玻璃有合成配方并可用作聚落外壳。 [木卫二生态](42-planetary-frontier.md) · [玻璃配方](../forge/src/main/resources/data/immersiveastra/recipes/europa_tempered_glass.json) |
| 比邻星 b | 9 | 六项为刷怪蛋。调查追踪器用于定位。心灵控制器和菌丝权杖对应蚁后、菌王的战利品。 [心灵控制器](../forge/src/main/resources/data/immersiveastra/loot_tables/entities/proxima_ant_queen.json) · [菌丝权杖](../forge/src/main/resources/data/immersiveastra/loot_tables/entities/proxima_fungal_king.json) |
| 交易与劫掠 | 9 | 五项为刷怪蛋。其余是交易站白砖、钥匙、前兆药水和刺客药水。前兆药水有劫掠哨站战利品来源，另三项的常规生存获取需按贸易或结构路线单独复验。 [交易站](../forge/src/main/java/cn/minerealms/ImmersiveAstra/frontier/exchange/Exchange.java) · [哨站战利品](../forge/src/main/resources/data/immersiveastra/loot_tables/chests/interstellar_raider_outpost.json) |
| 航空及防空 | 6 | 四种套件和两种弹药均有 Forge 配方，包括太空战斗机、太空轰炸机和两种架设设备。 [配方目录](../forge/src/main/resources/data/immersiveastra/recipes/frontier/) |

## 维护目录

- [共享分类和显示条件](../common/src/main/java/cn/minerealms/ImmersiveAstra/catalog/ItemCatalog.java) 决定顺序、所属页面和联动条件。[创造栏构建](../common/src/main/java/cn/minerealms/ImmersiveAstra/catalog/CreativeInventory.java) 从实际注册表取得物品。新增 ID 需要同时接入实际注册逻辑和目录。
- [行星序列](../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/PlanetSeries.java) 和 [行星注册](../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/PlanetContent.java) 管理 16 组共 160 项内容。玻璃类、工作站编解码和事件接口分别放在 [Forge](../forge/src/main/java/cn/minerealms/ImmersiveAstra/platform/forge/PlanetRegistration.java) 与 [NeoForge](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/platform/neo/PlanetRegistration.java)。
- [火箭套件表](../common/src/main/java/cn/minerealms/ImmersiveAstra/hv/FlightKitSpec.java) 约束型号和推进方案。[舱段表](../common/src/main/java/cn/minerealms/ImmersiveAstra/station/StationBayId.java) 保留历史主控映射。两端的 Gradle `check` 都包含 `verifyCatalog`，可在不开游戏的情况下检查这些定义。

### 用完整联动包复核

1. 按 [Forge 测试服说明](../tools/server_fixtures/docking/README.md) 准备独立的本地测试目录，使用同一个 `forge.gradle` 初始化脚本，设置 `-Dastra.audit.mode=catalog`。测试结束后不带初始化脚本重新运行 `check renameJar`，生成正式包。
2. 先构建 1.21.1 的 jar，再按 [NeoForge 测试服说明](../tools/server_fixtures/docking/neo/README.md) 选择新 Run，传入 `-Mode catalog`。
3. 两份日志都应出现 `CATALOG_AUDIT COMPLETE`。各自的游戏目录会生成 `catalog.tsv` 和 `catalog-recipes.txt`。保留两个文件的相对位置，运行下列命令并替换路径。

```text
python tools/verify_item_registry.py forge-game/catalog.tsv forge.jar neo-game/catalog.tsv neo.jar --csv IA-items.csv
```

[服务端检查](../tools/server_fixtures/docking/java/audit/CatalogAudit.java) 实际构建各分类，检查搜索、重复、遗漏、GT 主控身份和加载 GCYR 时的月面群系特性。[跨版检查](../tools/verify_item_registry.py) 另查 25 个共有配方 ID、4 个分版配方 ID、中英文名称和普通物品模型引用。它不渲染客户端画面，也不模拟玩家走完发射和建站流程。


仅需重算分页和两端的可见差集时，可用两份 TSV 直接生成表格及 CSV。

```text
python tools/verify_item_registry.py --summary forge-game/catalog.tsv neo-game/catalog.tsv --csv IA-exclusive.csv
```
