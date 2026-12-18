# 月球与水星天气、资源和生命调查

本页梳理月球 `gcyr:luna` 与水星 `gcyr:mercury` 的环境边界和 IA 既有资源。两者没有能像地球大气那样持续输运天气颗粒的稠密大气；游戏的扬尘与太阳风事件只模拟局部暴露和操作窗口，不会把世界设为可呼吸环境或改写地形。

## 现实依据与游戏映射

| 地点 | 观测依据 | IA 现有环境与资源 | 生命与虚构边界 |
| --- | --- | --- | --- |
| 月球 | 月面覆盖由撞击磨碎的月壤。NASA 记载阿波罗时期观察到细尘尖锐、磨蚀且容易附着装备；航天器、车辆或采掘扬起的月尘会污染光学件和机构。月球没有能产生地表风暴的稠密大气。永久阴影区有较高浓度水冰证据。[NASA 黏附月尘研究](https://www.nasa.gov/missions/artemis/clps/nasa-science-payload-to-study-sticky-lunar-dust-challenge/) · [NASA 月球事实](https://science.nasa.gov/moon/facts/) · [NASA 月尘清理技术](https://science.nasa.gov/science-research/science-enabling-technology/technology-highlights/new-moon-duster-will-help-clean-nasa-assets-in-space/) | `gcyr:lunar_mare` 与 `gcyr:lunar_plains` 用 `gcyr:lunar_stone`/月壤地表；IA 配置钛铁矿、锡石实体矿，GTCEu 有 `minecraft:water` 与 `gtceu:helium_3` 基岩流体脉。流体是游戏内地下勘探资源；现实水的分布受水合物、极区冷阱等条件限制，氦-3 的工业规模开采也仍属设想。[月球群系与矿物规划](58-biomes.md) · [行星工业路线](../57-planet-industries.md) | 目前已实现的月球重点是古城、研究所、设施居民、守卫和检修机等遗址/文明内容，不是已发现的原生生物。现实没有月球生命证据。文档中提到的「玻脉尘螺」是遭遇设计稿构想，不能当作已注册生物或科学发现。[月球生态盘点](../42-planetary-frontier.md#野外生态缺口) · [遭遇方案](58-encounters.md#16-个地点的内容规划) |
| 水星 | 水星有较弱但真实的行星磁场，磁层受太阳风强烈驱动，磁重联和粒子沉降变化很快；NASA 观测到磁场可将太阳风等离子体引导至局部区域。两极永久阴影深坑可能保存水冰。水星薄外逸层不是可供风暴扬尘的地表大气。表面受太阳辐照和温度循环影响强。[NASA 水星事实](https://science.nasa.gov/mercury/facts/) · [MESSENGER 科学总结](https://science.nasa.gov/wp-content/uploads/2023/04/MESSENGER_at_Mercury_Sci_HighlightsTAGGED.pdf#page=26) | 当前基线为 `gcyr:mercury_deltas`，实体矿包含白钨矿、辰砂；GTCEu 基岩脉登记 `gtceu:mercury` 与 `gtceu:helium`。工业汞与氦是矿区产物，不表示地表敞口液态汞湖或可呼吸氦气。[水星群系规划](58-biomes.md) · [行星工业路线](../57-planet-industries.md) | NASA 将水星归为不适合已知生命的环境。IA 当前的碎岩甲虫、裂隙岩蛛及巡日设施书记机、掘进机属于玩法设定，不能解释成自然生命发现。[NASA 水星事实](https://science.nasa.gov/mercury/facts/) · [水星遭遇设计](58-encounters.md#16-个地点的内容规划) |

## 事件玩法

分类器返回 `0` 安全、`1` 轻微、`2` 常规、`3` 峰值。强度由坐标、事件种子和经过秒数确定；条带在整个坐标平面周期重复，事件首尾降低一级。

玩家在月海或月球平原开采月岩会扬起半径 16 格、持续 34 秒的局部粉尘。前 6 秒最强，19 秒后只剩轻微沉降。4 格、10 格以外依次衰减，顶盖降低两级。近处连续开采不会逐刻重置扬尘。
- **水星太阳风粒子增强。** 仅在既有 `mercury_deltas` 中的活动事件计算。种子选定方向，等离子体暴露带每 1,024 格重复并以每秒 6 格移动；距带 64、160、288 格分别为峰值、常规、轻微。遮蔽降低一级，地下深度达到 8 格再降低两级。该条带是对水星动态磁层局部粒子沉降的游戏抽象，不代表精确复现磁场足迹或事件预报。返回掩体或深入岩层是可靠的短时对策。

事件只报告暴露等级。光伏、温控、传感器、电池或样品污染等结果由调用方决定；分类器不改天气、区块与库存。[实现：Airless.java](../../common/src/main/java/cn/minerealms/ImmersiveAstra/environment/weather/Airless.java)

## 可复查的 IA 资源条目

- [月球水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/ev/luna_water.json) · [月球氦-3 脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/ev/luna_helium_3.json) · [月球实体矿群系标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/luna.json)
- [水星汞脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/mercury_mercury.json) · [水星氦脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/mercury_helium.json) · [水星实体矿群系标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/mercury.json)

上述 GTCEu 流体矿脉是游戏勘探配置。它们不代表现实中有可直接抽取的液态水、汞或氦湖。
