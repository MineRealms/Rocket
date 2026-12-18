# 木卫三与巴纳德 C 的局地天气研究

本文记录木卫三磁扰与 IA 虚构行星巴纳德 C 的墨潮事件。NASA 页面是木卫三现实依据；巴纳德 C 的地貌、环境、矿脉和天气均为模组设定。游戏中 0–3 的强度、方块间距和事件时长只用于玩法，不能当作现实灾害率或物理量。

## 研究依据与边界

### 木卫三：双重磁场与极光带

伽利略号确认木卫三具有卫星中已知的独立内禀磁场和磁层。它同时处于木星磁场中；哈勃对极光带摆动的观测支持木星磁场变化会影响木卫三局地磁环境，也为地下盐水海洋提供证据。木星系的带电粒子会轰击木卫三极区冰面。这里的天气事件只表示磁场和极光读数短时偏移，不等于地表热风或直接伤害。[NASA：木卫三事实页](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/facts/) · [NASA：木卫三探测史](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/exploration/) · [NASA：木星磁层](https://science.nasa.gov/jupiter/jupiter-facts/)

Juno 的红外观测报告在木卫三表面观察到矿物盐和有机化合物。它们是表层成分记录，不是生命迹象；目前没有确认木卫三存在生命。地下海洋有宜居性研究价值，但海洋结构、盐度和生命问题仍待进一步探测。[NASA：木卫三表面盐类与有机物](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/) · [NASA：Ganymede 的红外观测](https://science.nasa.gov/resource/ganymede-in-infrared-juno/)

### 巴纳德 C：模组世界设定

`immersiveastra:barnarda_c`、乳光渗流层、未知液体及墨潮都是 IA 的虚构内容。不得将其当作已发现的真实行星或真实流体。当前文档把未知液相做成独立 UV 基岩脉和密封样瓶；地表不会因为天气事件凭空产生可搬运的流体。[IA：行星环境资料与虚构天体声明](../58-planet-environment.md) · [IA：巴纳德 C 工业路线](../57-planet-industries.md#巴纳德-c-的不明液体)

“墨潮”是游戏化的局地液相涌动：乳光渗沟会有受种子控制的潮锋推进，干地先收到弱接近提示，湿地的信号更强。此机制不宣称对应任何现实天体上的潮汐、潮汐锁定液体、已知生命或真实生态。

## IA 已有资源与生物调查

| 地点 | 游戏内资源与样品 | 调查玩法 | 现实边界 |
| --- | --- | --- | --- |
| 木卫三 `immersiveastra:ganymede` | 实体铬铁矿、磁铁矿；ZPM 级虚拟流体脉为水和氩；`geo_ganymede_01` 磁纹角砾岩、`geo_ganymede_02` 古沟冰层；三向校磁柱、磁偏仪刻盘、定向磁砂、交错叠芯和低噪声接收片 | 磁扰时用三个校磁柱彼此交叉复测，把磁偏标为低可信度，转用可见地标或非磁航向返程。表层冰、暗色物和盐类分别封装，并做空白样与污染记录；任何有机物读数只列化学成分，不登记为生物。 | 有内禀磁场、极光、冰面、海洋证据以及 Juno 的盐类和有机物观测。IA 的矿种、矿量、设备与样品配方是玩法抽象。 |
| 巴纳德 C `immersiveastra:barnarda_c` | 实体重晶石、方铅矿；UV 级虚拟流体脉为 `immersiveastra:barnard_c_unknown_liquid` 与氩；`geo_barnarda_c_01` 墨潮沉积岩、`geo_barnarda_c_02` 乳光渗流层；墨潮取样签、未知液相样瓶、辉纹分离片、异相记录匣 | 比较干态、湿态与封存对照样品的光谱响应和相态变化。任何随温度、光照或流速变化的“辉膜”信号均标为模组虚构实验材料的异常响应；设置空白容器，不能单凭周期或发光认定生命。 | 该地点与未知液体没有现实观测依据。采样对象、流体化学、墨潮、辉膜和所有生物结果都是游戏设定。 |

现有资源入口：[SurveySite / 行星档位](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/SurveySite.java) · [共享行星工艺](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/PlanetProcess.java) · [木卫三水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/ganymede_water.json) · [巴纳德 C 未知液体脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/barnarda_c_barnard_c_unknown_liquid.json) · [木卫三实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/ganymede_chromite_ore.json) · [巴纳德 C 实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/barnarda_c_barite_ore.json)

生态剧情也要保持来源清楚：木卫三的拾磁机和巴纳德 C 的辉膜观察所属于 IA 的遭遇设计；若实现辉膜，它只是一种虚构的样品行为，不是木卫三或巴纳德恒星系生命发现。[IA：行星生物与遭遇规划](58-encounters.md)

## 事件判定：`OuterWorlds.intensity`

`OuterWorlds` 是无世界状态的 Java 17 纯函数。相同位置、群系和 `phase` 种子在 Forge 与 NeoForge 返回相同值；无效时刻、未知天体或不支持的群系返回 0。判定用整数坐标与固定哈希，没有逐 tick 随机数、地形改写或每次调用新建集合。

| 事件 | 空间与时间变化 | 可读线索与对策 |
| --- | --- | --- |
| 木卫三磁扰 | 只作用于 `ganymede_aurora_belt`、`ganymede_old_crust` 与旧键 `ganymede`。种子选择 X 或 Z 为横向轴和带偏移；一条磁活动带在事件持续时间内横移 512 格，并按 512 格坐标周期循环。极光带离活动带 8、20、38 格内空间等级为 3、2、1；旧壳和旧群系只在 12 格内出现 1。强度脉冲以事件中段为中心，随种子偏移 ±4 个百分点，距中心 9、21、34 个百分点内的时间等级为 3、2、1；最终取空间和时间等级较低值。 | 由磁偏刻度、相位接收读数漂移和天空极光方向表现。磁场会穿过普通岩层、液体和屋顶，所以躲进室内不消除读数偏差；等活动带移走、交叉校准或改用地标方位。该强度不是粒子辐射剂量，辐射仍按木星系空间环境单独处理。 |
| 巴纳德 C 墨潮 | 只作用于 `barnarda_c_seep`、`barnarda_c_highlands` 和旧键 `barnarda_c`。种子选择 X/Z 横向轴和相态潮锋偏移；潮锋在事件中横移 256 格，并以 256 格坐标周期循环。距潮锋 12、32、64 格内基础等级为 3、2、1。潮湿时再加一级、最高为 3；干地仅给一级前兆。高地上限 1，旧群系上限 2。屋顶减一级，浅处置地或避开地表，并从渗沟撤到高处可减轻暴露；深度至少 4 格时为 0。 | 渗沟的液面/光泽、沉积边线和取样槽相位读数可以作预兆。天气只给风险值，不向地面写入未知液体；设备用密封取样与干燥高台等待下一窗口。所有潮汐视觉和液相反应都是虚构玩法。 |

所有距离、带宽、横移长度和 0–3 等级都是方块尺度的玩法参数，不代表真实磁层尺寸、木卫三极光高度、 Barnard C 地貌或任何已测流体速度。磁扰不应伤害玩家或破坏方块；墨潮可触发短暂沉积或采样暂停，但不应永久改写地形、生成无限液体或产生维修账单。

## 参考资料

- [NASA：木卫三事实页](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/facts/)
- [NASA：木卫三探测史与磁层](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/exploration/)
- [NASA：木星磁层与辐射环境](https://science.nasa.gov/jupiter/jupiter-facts/)
- [NASA：Juno 对木卫三的红外观测](https://science.nasa.gov/resource/ganymede-in-infrared-juno/)
- [IA：外行星与墨潮天气提案](space-weather-and-hazards.md)
- [IA：群系和采样区清单](58-biomes.md)
- [IA：遭遇和虚构生物规划](58-encounters.md)
