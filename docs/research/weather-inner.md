# 金星与火星天气、资源和生命调查

本页给金星 `gcyr:venus`、火星 `gcyr:mars` 的环境事件提供现实边界，并记录 IA 现有资源与生态。现实观测和游戏设定分开列；天气数值、地图尺度与生物均是玩法设计，不是行星实测。

## 现实依据与游戏映射

| 地点 | 观测依据 | IA 现有环境与资源 | 生命与虚构边界 |
| --- | --- | --- | --- |
| 火星 | NASA 将火星描述为稀薄、以二氧化碳为主的大气和尘埃世界；地方沙暴有时合并为区域或全球尘暴。2018 年全球尘暴遮蔽地表，机遇号因太阳能不足失联。现代水主要以地下浅层及极区水冰等形式存在，稀薄气压下液态水难以长期留在地表。[NASA 火星资料](https://science.nasa.gov/mars/facts/) · [NASA 火星尘暴与机遇号](https://science.nasa.gov/solar-system/planets/mars/10-things-dust-in-the-wind-on-mars-and-well-beyond/) | `gcyr:martian_wastelands`、`gcyr:martian_canyon_creek`、`gcyr:martian_polar_caps` 使用 `gcyr:martian_rock` 母岩。IA 有赤铁矿、软锰矿实体矿生成；GTCEu 基岩矿脉配置含 `minecraft:water` 与 `gtceu:methane`。这是游戏内可勘探的流体脉，不表示地表存在可流淌的水或甲烷湖。[火星群系与矿物](58-biomes.md#火星--5-群系) · [工业路线](../57-planet-industries.md#行星原料与加工) | 火星驮兽、盐壳虫、洞穴伏击兽以及赤穹城居民、卤地作物均为 IA 虚构生态或人工农业。NASA 未发现火星现存生命的确定证据；原核生命是否曾适居仍是研究问题。NPC 和作物不是对实地生命发现的复现。[NASA 火星资料](https://science.nasa.gov/mars/facts/) · [生态设计](58-encounters.md#地点遭遇方案) |
| 金星 | 金星表面约 467°C，地表气压约为地球海平面的 93 倍；厚大气以二氧化碳为主，硫酸云位于大气层中。云顶附近温压比地表温和，但强酸和低水活度仍是生命假说的难点。地表不适宜已知生命。NASA 说明云层中的微生物可能性尚无证据确认。[NASA 金星资料](https://science.nasa.gov/venus/venus-facts/) · [NASA 行星保护：金星](https://sma.nasa.gov/sma-disciplines/planetary-protection) | 地表有 `gcyr:venus_barren_plains`、`gcyr:venus_eroded_plains`；地下由 `immersiveastra:venus_sulfur_caverns`、`immersiveastra:venus_basalt_rifts`、`immersiveastra:venus_nickel_galleries` 分层。IA 的基岩矿脉资源含硫、闪锌矿、黄铁矿、黝铜矿，以及 `gtceu:sulfuric_acid`、`gtceu:sulfur_dioxide` 流体。它们是可勘探矿脉/工业流体，不等同于地表液态酸湖或降雨。[金星群系规划](58-biomes.md#金星--6-群系其中-3-个在地下) · [工业路线](../57-planet-industries.md#行星原料与加工) | VenusResident、金星洞穴蝠、鸣廊爬行者与灰烬先知等是游戏原创居民或生物；硫洞热逸气也属于游戏危险设定。地表与已知环境不支持这些生态。云层微生物只可作为待验证的科学问题，不能写成现实发现。[金星生态与遗址](58-encounters.md#地点遭遇方案) · [火星与金星实体代码](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/venus/VenusContent.java) |

## 事件玩法

分类器返回 `0` 安全、`1` 轻微、`2` 常规、`3` 峰值。事件种子与玩家坐标、经过秒数一起确定读数；没有随机数调用或逐刻持久状态。调用方传入有效事件时段，事件开头和尾声降低一级。

- **火星扬尘。** 种子从四个轴向/斜向中选一个移动尘暴前缘，前缘每秒走 4 格，平行前缘每 1,440 格重复；强度按距前缘 80、192、384 格分成峰值、常规、轻微三档。峡谷溪谷、潮湿位置各降一级；不露天降两级，地下深度达到 6 格再降一级。这样可在旷野追踪尘墙，也能进峡谷或掩体等待；任意坐标都有可复查的尘带与安全带。强度只描述天气暴露，电量、滤网和视距变化由调用方处理。
- **金星硫酸气溶胶。** 仅在露天的两种既有地表群系中计算移动条带，速度每秒 2 格，平行条带每 1,024 格重复，距条带 40、120、256 格对应峰值、常规、轻微。它是高空硫酸云变化在有限高度世界内的玩法代理，不代表地表正下硫酸雨或制造流体。进有顶空间或地下即避开这项天气。
- **金星地下热逸气。** 仅在硫磺洞穴或玄武裂谷、且采样点标记 `nearVent` 时出现。事件种子安排 240 秒循环：前 24 秒峰值、接下来的 34 秒常规、再 38 秒轻微，其余时间安全；深度达到 18 格增加一级，潮湿处降一级。玩家可离开喷口影响范围，观察脉冲间隔再采样。该热喷流是游戏假设；现实资料支持金星的高温与火山地貌，却没有证明此类洞穴口令式喷气行为。

实现位于 [InnerWorlds.java](../../common/src/main/java/cn/minerealms/ImmersiveAstra/environment/weather/InnerWorlds.java)。空间条带只依赖整数坐标、事件种子和整数时间，查询不建临时对象；天气不会改动既有地形、区块或资源库存。

## 可复查的 IA 资源条目

Forge 主资源树记录了 GTCEu 火星水/甲烷与金星硫酸/二氧化硫流体矿脉，以及相应矿脉材料；实体矿和群系标签给出可采表层与母岩。NeoForge 按项目资源打包规则消费同源配置。

- [火星水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/iv/mars_water.json) · [火星甲烷脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/iv/mars_methane.json) · [火星矿物标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/mars.json)
- [金星硫酸脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/venus_sulfuric_acid.json) · [金星二氧化硫脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/venus_sulfur_dioxide.json) · [金星硫矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/luv/venus_sulfur.json) · [金星矿物标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/venus.json)

IA 资源配置体现的是加工和探索玩法。采到水脉不表示现实火星存在稳定地表液态水；采到金星硫酸脉也不表示现实地表存在可泵送的硫酸湖。
