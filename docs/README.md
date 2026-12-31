# Immersive Astra 文档

[全仓待办](../TODO.md) · [当前问题报告（2026-12-31）](audit/current-issues-20261231.md) · [工业进度](../WIP.md) · [实测与未覆盖范围](audit/p0-p2-ecb88c6e.md)

第一次玩，打开 [Forge 1.20.1 玩家手册](wiki/README.md)。第一次搭开发环境，先选 [Forge 1.20.1](38-development-runtime-bundle.md) 或 [NeoForge 1.21.1](../neoforge/README.md)。两版物品和可选联动的差异见[创造栏对照](creative-inventory.md)。

[指令和管理员权限](commands.md) · [实机与模型图集](gallery/README.md) · [主带与货运测试记录](audit/2026-12-20-belt-and-freight.md) · [历史资料](archive/README.md)

[火星第一片露天农田](environment-restoration.md) · 环境监测、治理配方、密闭舱与全球工程。

[行星环境反馈与宜居化研究](research/planet-environment-loop.md) · 对照 IIIC、Pollution 和异星工厂，讨论工厂排放、地下居住与行星工程。含离线算例，属于设计提案。

## 从地面飞到主带

| 想做什么 | 从这里开始 | 下一步 |
| --- | --- | --- |
| 放飞第一枚火箭 | [HV 试验台与无人首航](27-hv-first-flight.md) | [L-10 导航中继](wiki/README.md#用-l-10-布设中继) · [发射场与型号](50-launch-production-readiness.md) · [C-20 加注与 S-50 接驳](flight-tanker-and-crew.md) |
| 登舱和登月 | [LP-2 登舱电梯](33-lp2-elevator-integration.md) · [地月换乘](29-player-stations-and-static-lunar-travel.md) | [宇航服与装备](35-equipment-models-and-eva.md) · [月样与研究](36-research-logistics-and-eva-power.md) |
| 建一座空间站 | [地面设计与轨道施工](60-procedural-station-construction.md) · [舱段与升级](40-modular-orbital-station.md) | [多人授权与泊位](52-station-multiplayer-and-asteroid-belt.md) · [靠泊故障](station-docking-safety.md) |
| 让空间站运转 | [重力与供暖](orbital-field-control.md) · [轨道动力](orbital-propulsion.md) | [灾害与出舱维修](station-risk.md) · [工程白板](55-engineering-whiteboard.md) |
| 建船与驾驶 | [轨道造船厂](orbital-shipyard.md) · [接驳控制站](vessel-docking.md) | [移动生产线](live-vessels.md) · [推进系统制造](propulsion-manufacturing.md) · [战斗机与轰炸机](space-aircraft.md) |
| 去小行星带 | [航线、打捞与拖曳](asteroid-belt.md) | [船载采矿](vessel-docking.md#用货运模块开采小岩体) · [陨石雨与救援](64-belt-hazards.md) |

## 货运与工厂

- **殖民工程**　[从第一张订单到第二母港](colony-industry.md)介绍收货总线登记、厂区压力、UV 保供演练与 UHV 前哨投运。
- **第一条航线**　先读[发运、接收与退款](42-freight-dispatch.md)，再照[地面到轨道的工作流](43-telemetry-workflows.md)接线。需要一套完整样例时看[轨道工厂](48-factory-showcase.md)。
- **查故障**　核对[机器与节点能力](45-workflow-machine-coverage.md)、[受控仓和货权](47-automation-cargo-custody.md)、[实体管线和信号](49-pipe-automation-design.md)。
- **扩容**　[H-40 与 LP-3](51-h40-lp3-design.md) · [X-60 电梯调度](54-x60-elevator.md) · [重型电梯](34-heavy-space-elevator-design.md#当前实现) · [行星际货船](orbital-freighter.md) · [轨道组装和扭曲场发电](69-warp-field-and-orbital-assembly.md)。

## 行星与探索

| 主题 | 资料 |
| --- | --- |
| 出发前 | [目的地和返回路线](53-planet-expeditions.md) · [环境与采气](58-planet-environment.md) · [天气和防护](planet-weather.md) · [工厂、沙暴与前哨](industrial-environment.md) |
| 资源和工业 | [当地原料](40-planetary-materials.md) · [现场采样](57-planet-industries.md) · [太空矿机](41-space-mining.md) · [月球工业配方](31-lunar-industrial-recipes.md) · [制造等级](39-lv-uhv-manufacturing.md) |
| 文明与遗址 | [月球古都](lunar-resonance.md) · [火星赤穹城](mars-city-redvault.md) · [星际交易所](mars-exchange.md) · [金星深井](venus-wells.md) · [琉璃圣城](venus-glaze-city.md) |
| 野外与居民 | [水星](mercury-frontier.md) · [比邻星 b](proxima-frontier.md) · [宜居化](41-planetary-habitats.md) · [农业与食物兼容](food-compatibility.md) · [原住民](bandfolk/README.md) · [星际劫掠者](interstellar-raiders.md) |
| 选装玩法 | [亚尔夫海姆](alfheim-gate.md) · [魔法推进](37-pollution-and-arcane-propulsion-plan.md) · [格雷武库](../armory/README.md) · [TaCZ](wiki/tacz.md) |

## 开发与维护

[展示存档规划与验收](70-showcase-save-plan.md) · [双版本回归结果](audit/p0-p2-ecb88c6e.md#待办清理时的复测) · [早期排查快照](audit/wip-ecb88c6e.md)

- **依赖**　[开发库](../forge/libs/README.md) · [双版本移植与联测](audit/1.21/README.md) · [锁定组合](audit/1.21/10-version-matrix.md)。
- **实现与设计**　[行星后端](22-provider-decoupling.md) · [星历与渲染](25-celestial-simulation-and-rendering.md) · [主带区块与投影](belt-entity-study.md) · [移动方块研究](research/moving-blocks.md) · [气象依据](research/planet-weather-sources.md)。方案中的候选功能以各页注明的开发状态为准。
- **复现**　[货运与电梯专服](../tools/server_fixtures/orbital_freight/README.md) · [主带与接驳](../tools/server_fixtures/docking/README.md) · [NeoForge 专服](../tools/server_fixtures/docking/neo/README.md) · [主带待办](61-asteroid-backlog.md) · [船损验收](64-belt-hazards.md#测试优先级)。
- **素材与来源**　[航天器资产](../art/spacecraft/README.md) · [星历数据](third-party-celestial-data.md) · [地球贴图](texture-credits.md) · [航天器素材](third-party-hv-assets.md) · [音效](rocket-audio-credits.md)。
