# 三维航天器材与宇航服

[HV 到 UV 远征武器与道具设计提案](62-expedition-equipment.md)

> 2026-12-09 后续更新：[36-research-logistics-and-eva-power.md](36-research-logistics-and-eva-power.md) 记录 EVA 电力、站内充电及研究/物流新增实现，状态为 **COMPILED ONLY / 未运行验证**。下文保留原有资产与运行验证历史，不代表新增电力链已完成运行验收。

2026-12-09。对应材料审计：[34-material-chain-and-equipment-audit.md](archive/34-material-chain-and-equipment-audit.md)。

## 交付资产

- Blender 源文件：[`art/equipment/eva_equipment.blend`](../art/equipment/eva_equipment.blend)。38 件手持物品排成一行，另有一套六骨骼宇航服；第 30 帧展示手脚运动。
- [器材总览](../art/equipment/overview.png)、[器材细节](../art/equipment/equipment_detail.png)、[补给芯](../art/equipment/cartridge_detail.png)。
- [宇航服正面](../art/equipment/suit_front.png)、[背面](../art/equipment/suit_back.png)、[头盔特写](../art/equipment/suit_closeup.png)、[关节动作](../art/equipment/suit_articulation.png)。
- 清单与尺寸：[`art/equipment/asset_manifest.json`](../art/equipment/asset_manifest.json)。共 46 个模型、28300 三角形、575 个分别封闭的实体。

手持范围覆盖现有 HV / 登月模块的全部 37 个物品，加一件新补给芯：P-01 / L-10 / C-20 分系统与总套件、发动机、储箱、航电、回收件、密封件、储箱板、电池片、热盾、生命保障、对接圈、月球着陆器、转移级、站包、站框、站核心、样品罐、记录仪、任务证明和认证板。

这些手持模型是库存中部件的缩比展示，物品掉落、展示框、第一/第三人称和 GUI 共用资产。已有物品 ID、任务 NBT 和制造配方用途保留。认证板和月球数据有模型，不代表其研究链已经完成。

## 宇航服行为

`immersiveastra:hv_eva_kit` 现在是胸甲槽的一件式整套承压服。右键装备；头盔、背包、双臂、双腿和靴子随玩家骨骼运动。第一人称空手替换为密封手套。穿戴时隐藏基础玩家皮肤，避免头盔内部出现玩家头部；卸下时恢复。

- 背包中的备用服不提供真空保护。只有已装备且未耗尽的服提供保护。
- 真空中每 20 个服务端 tick 消耗一秒补给，容量 1800 秒；安全舱室或站内宜居区域停止消耗。
- 原 `UsedSeconds` NBT 继续使用，旧存档物品需要穿到胸甲槽。非法超大/负数使用量按容量范围处理。
- 悬浮提示与物品条显示剩余氧气/吸收剂。耗材计时是游戏单位，不是按真实呼吸流量进行的生理模拟。
- 压力服占胸甲槽，因此不能同时穿鞘翅。首航调试用鞘翅和正式 EVA 是不同装备配置。

## 制造与维护

新增 `immersiveastra:eva_life_support_cartridge`，包含氧气瓶、吸收剂盒、干式接头、状态表和承载框。

| 产物 / 工序 | 输入 | 电压与时间 |
| --- | --- | --- |
| 补给芯 | 钢板 2、密封件 1、氢氧化钠粉 2、氧气 1000 mB | HV 480 EU/t，200 tick |
| 新宇航服 | 既有橡胶/玻璃/密封/电池/电子件/钢板，再加一芯 | HV 480 EU/t，600 tick |
| GTCA 增塑服 | 既有 DINP 替代路线，再加一芯 | HV 480 EU/t，600 tick |
| 使用过的服补充 | 一件使用过的宇航服 + 一芯，无序合成 | 2 格及以上合成区 |
| 站点补给 | 一芯 | 氧气与吸收剂各加 1800，各自封顶 18000 |

补充合成复制原服，只重置 `UsedSeconds`；保留名称、损伤、附魔和其他 NBT。满服、第二件服、第二个补给芯槽、无关物品均不匹配；一槽可有多芯，但每次合成只消耗一芯。合成预览不改变输入。

生命保障装置保留为造船/建站硬件，制造增加实际氧气和吸收剂输入；空间站不再消耗整套硬件补氧。手动补给与 GT 输入总线共用容量检查；全满、航行或损坏状态不接受补给。玩家路径继续检查站点所有权。

仍未拆分独立电量、水冷回路、过滤器寿命和压力损伤。没有声称换芯同时修复装甲或补充实际 GT 电池电量；这部分是后续维护设计。

## 现实材料依据与游戏取舍

NASA 的介绍把压力保持、保温和外部防护分别处理，背包还承担供氧、二氧化碳处理与热管理。因此本轮模型有承压躯干、关节褶环、面罩、管路和背包，而不是普通护甲换色。参考 [NASA Spacewalk Spacesuit Basics](https://www.nasa.gov/centers-and-facilities/johnson/spacewalk-spacesuit-basics/)。

Apollo 的 PLSS 使用氢氧化锂筒处理二氧化碳。本轮配方使用 GT 的氢氧化钠作为 HV 可达的吸收剂游戏抽象，不声称是 Apollo 原始化学配方。后续可以分出更轻的锂系滤芯、可再生吸附床及不同容量。参考 [NASA Apollo PLSS oxygen-ventilating circuit](https://www.nasa.gov/wp-content/uploads/static/history/alsj/LM15_Portable_Life_Support_System_ppP1-5.pdf)。

真实月样返回容器强调金属容器和多重密封，部分使用铟银密封。样品罐造型因此有独立封盖、密封圈和携行把手；当前物品没有实现污染或真空保持。参考 [Smithsonian Apollo sample container](https://www.si.edu/object/sample-container-special-evironmental-apollo%3Anasm_A19740862002)。

## 渲染实现

`EquipmentItem` / `EvaSuitItem` 在客户端提供统一 BEWLR，按 manifest 包围盒归一化。38 个物品 JSON 使用 `builtin/entity` 和各显示场景的固定变换。已有二维图标保留作粒子素材。

优先复用现有 Assimp 缓存加载 OBJ；缺少或导入失败时使用同一 Blender 导出的 `SpacecraftMesh` JSON。每件一张 96x96 色板，无需高分辨率贴图。模型、拟合信息和失败记录在资源重载时失效；不会每帧解析模型或 JSON。

宇航服按头、躯干、左右手、左右腿、左右靴共八件刚性网格跟随 vanilla 玩家骨骼，不新增每顶点蒙皮计算。标准和 slim 玩家渲染器均注册；不同体型、其他护甲层和第三方玩家动画的完整组合测试仍在后续清单。

生成命令：

```powershell
& 'G:/Program Files/Blender Foundation/Blender 5.3/blender.exe' --background --factory-startup --python tools/build_equipment_assets.py -- --render
python -B tools/build_equipment_item_models.py
python -B tools/build_equipment_item_models.py --check
```

`build_lunar_item_assets.py` 再生成二维图标时保留已经接上的三维 item JSON。

## 验证记录

- `gradlew build --offline` 通过；包含既有进度、星历和三型号飞行断言。
- `tools/equipment_runtime_suite.py` 在实际 GCYR 客户端内置服务器通过 22 项：装备槽、穿戴/耗尽保护、NBT 保持、合成输入边界、配方实际加载、双资源上限、满站不收费及状态拒绝。
- 实际 GCYR 月面 `gcyr:luna` 自然 tick：`UsedSeconds=1798` 增至 1800 后保护失效，恢复原服和测试位置；未用虚假玩家。
- 已查看原版和 RocketFlow 的第三人称、第一人称手持、空手手套、创造物品栏，以及强制备用网格的截图。光影没有存储的编译错误。
- 最终构建客户端的资源重载完成，套装和手持物品重新显示，Assimp 失败集合为空；验证记录为 `equipment-resource-reload.json`。
- 运行证据：`.local-cache/validation/equipment-runtime.json`、`equipment-vacuum.json`、`equipment-frames-final-*.json`。精选截图随资产保存在 `art/equipment/runtime/`。

本轮没有从矿石开始重走整个生存登月制造，也没有重跑 GTNN/GTCA 四种装包组合。工业替代静态契约脚本通过；这些证据不能代替实际制造和扩展组合验收。
