# 行星气象的观测依据与玩法取舍

这里保留天体环境、资源和生物的调查依据。游戏中的事件持续时间、防护方式和实际采样入口见[行星气象手册](../planet-weather.md)。各节中的候选方案不代表已启用的规则。

[地球与比邻星 b](#地球与比邻星-b) · [月球与水星](#月球与水星) · [金星与火星](#金星与火星) · [谷神星与冥王星](#谷神星与冥王星) · [木星高轨与土星环](#木星高轨与土星环) · [木卫一与木卫二](#木卫一与木卫二) · [土卫六与土卫二](#土卫六与土卫二) · [木卫三与巴纳德 C](#木卫三与巴纳德-c)

## 地球与比邻星 b

本页记录地球 `minecraft:overworld` 的轻微地磁极光和比邻星 b `gcyr:proxima_centauri_b` 的恒星耀斑暴露。恒星活动只属于各自星系；地球极光是视觉现象，比邻星耀斑才进入玩家暴露等级。

### 现实依据与游戏映射

| 地点 | 观测依据 | IA 现有环境、资源与生命 | 现实边界 |
| --- | --- | --- | --- |
| 地球 | 极光来自太阳风粒子经地球磁层导向后与高层大气碰撞。小幅地磁活动也会出现极光，因此有极光不代表地面居民正遭受危险剂量。[NASA 地球观测站：地磁暴与极光](https://science.nasa.gov/earth/earth-observatory/an-awesome-aurora-151254/) · [NASA：太阳风](https://science.nasa.gov/sun/what-is-the-solar-wind/) | 主世界沿用原版陆地、海洋和生物群落，不新增地面采矿资源。IA 的地球轨道空间矿脉有 `gtceu:hydrogen`、`gtceu:helium_3` 流体与镍、钛铁矿基岩矿脉，归属轨道地点，和地表环境分开。[轨道流体矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/iv/earth_orbit_hydrogen.json) · [轨道行星工业](../57-planet-industries.md#其他地点怎么搭) | 地球生物圈是现实存在的；本分类器不会改变动植物、气候、采矿或地面设备，只给出弱极光是否可见的等级。世界坐标被当作游戏画面中的极光幕位置，不当作真实地理纬度/经度。
| 比邻星 b | 比邻星是会随机发生亮度剧烈变化的耀斑星。NASA 对 Proxima b 的建模研究指出，高能辐射和频繁耀斑可能削弱其大气；实际大气是否存在、能否保留以及表面条件尚未确定。现有观测没有发现行星生命。[NASA/ESA：比邻星耀斑星](https://science.nasa.gov/asset/hubble/proxima-centauri/) · [NASA：Proxima b 大气存留模型](https://science.nasa.gov/universe/exoplanets/an-earth-like-atmosphere-may-not-survive-proxima-bs-orbit/) | IA 将它设为潮汐锁定的六群系世界。游戏内有氦、氩流体矿脉，铂、硫铂矿与硅酸盐相关资源；自然生态含红光掠虫、苔背兽、冰膜伏兽、夜帷鹿、日冠蜥，并有植物、授粉、食草、捕食和聚落。[群系方案](58-biomes.md) · [生态盘点](../42-planetary-frontier.md#野外生态缺口) · [工业资源](../57-planet-industries.md) | 潮汐锁定、有液态水、保护性磁层和整套地表食物链均是模组世界观或仍待验证的条件。IA 的动植物、聚落和活动耀斑是科幻设定，不是天文学观测结论。

### 事件玩法

等级为 `0` 安全、`1` 轻微、`2` 常规、`3` 峰值。

- **地球弱极光。** 仅露天时评估；种子确定一个轴向/斜向的极光幕，幕带每 768 格重复并以每秒 2 格移动。只在事件的中段输出一级，其余时间为零。等级完全是视觉提示，调用方可据此绘制弱光幕；不影响玩家、无线电、能源、温控或地面天气。
- **比邻星 b 耀斑。** 仅在明面、暮带、暗面三个既有地表群系评估，地下菌床不入候选。种子选择方向和坐标偏移，粒子暴露带每 1,536 格重复并以每秒 10 格移动，距带 72、192、352 格分为峰值、常规、轻微。事件沿八等分先升后降；厚顶棚降一级，地下深度达到 4 格、12 格再各降一级。玩家可在预报与光照/仪表征兆出现后退至岩层或地下避峰。坐标带是未知磁层和地表屏蔽差异的玩法抽象，不能用来预测真实 Proxima b 的磁极足迹。

分级只报告环境读数。遮蔽的实际效果、设备行为和生物反应由调用方决定，不在此分类器中扣减物资、伤害玩家或改写生物。[实现：Stellar.java](../../common/src/main/java/cn/minerealms/ImmersiveAstra/environment/weather/Stellar.java)

### 可复查的 IA 资源条目

- [比邻星 b 氦脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/proxima_centauri_b_helium.json) · [比邻星 b 氩脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/proxima_centauri_b_argon.json) · [比邻星 b 矿物脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/zpm/proxima_centauri_b_platinum.json) · [比邻星生物代码](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/fauna/PlanetFauna.java)

GTCEu 的氦、氩、铂和硫铂条目是游戏内工业勘探设定。它们不代表已从 Proxima b 取回地质样品。

## 月球与水星

本页梳理月球 `gcyr:luna` 与水星 `gcyr:mercury` 的环境边界和 IA 既有资源。两者没有能像地球大气那样持续输运天气颗粒的稠密大气；游戏的扬尘与太阳风事件只模拟局部暴露和操作窗口，不会把世界设为可呼吸环境或改写地形。

### 现实依据与游戏映射

| 地点 | 观测依据 | IA 现有环境与资源 | 生命与虚构边界 |
| --- | --- | --- | --- |
| 月球 | 月面覆盖由撞击磨碎的月壤。NASA 记载阿波罗时期观察到细尘尖锐、磨蚀且容易附着装备；航天器、车辆或采掘扬起的月尘会污染光学件和机构。月球没有能产生地表风暴的稠密大气。永久阴影区有较高浓度水冰证据。[NASA 黏附月尘研究](https://www.nasa.gov/missions/artemis/clps/nasa-science-payload-to-study-sticky-lunar-dust-challenge/) · [NASA 月球事实](https://science.nasa.gov/moon/facts/) · [NASA 月尘清理技术](https://science.nasa.gov/science-research/science-enabling-technology/technology-highlights/new-moon-duster-will-help-clean-nasa-assets-in-space/) | `gcyr:lunar_mare` 与 `gcyr:lunar_plains` 用 `gcyr:lunar_stone`/月壤地表；IA 配置钛铁矿、锡石实体矿，GTCEu 有 `minecraft:water` 与 `gtceu:helium_3` 基岩流体脉。流体是游戏内地下勘探资源；现实水的分布受水合物、极区冷阱等条件限制，氦-3 的工业规模开采也仍属设想。[月球群系与矿物规划](58-biomes.md) · [行星工业路线](../57-planet-industries.md) | 目前已实现的月球重点是古城、研究所、设施居民、守卫和检修机等遗址/文明内容，不是已发现的原生生物。现实没有月球生命证据。文档中提到的「玻脉尘螺」是遭遇设计稿构想，不能当作已注册生物或科学发现。[月球生态盘点](../42-planetary-frontier.md#野外生态缺口) · [遭遇方案](58-encounters.md#16-个地点的内容规划) |
| 水星 | 水星有较弱但真实的行星磁场，磁层受太阳风强烈驱动，磁重联和粒子沉降变化很快；NASA 观测到磁场可将太阳风等离子体引导至局部区域。两极永久阴影深坑可能保存水冰。水星薄外逸层不是可供风暴扬尘的地表大气。表面受太阳辐照和温度循环影响强。[NASA 水星事实](https://science.nasa.gov/mercury/facts/) · [MESSENGER 科学总结](https://science.nasa.gov/wp-content/uploads/2023/04/MESSENGER_at_Mercury_Sci_HighlightsTAGGED.pdf#page=26) | 当前基线为 `gcyr:mercury_deltas`，实体矿包含白钨矿、辰砂；GTCEu 基岩脉登记 `gtceu:mercury` 与 `gtceu:helium`。工业汞与氦是矿区产物，不表示地表敞口液态汞湖或可呼吸氦气。[水星群系规划](58-biomes.md) · [行星工业路线](../57-planet-industries.md) | NASA 将水星归为不适合已知生命的环境。IA 当前的碎岩甲虫、裂隙岩蛛及巡日设施书记机、掘进机属于玩法设定，不能解释成自然生命发现。[NASA 水星事实](https://science.nasa.gov/mercury/facts/) · [水星遭遇设计](58-encounters.md#16-个地点的内容规划) |

### 事件玩法

分类器返回 `0` 安全、`1` 轻微、`2` 常规、`3` 峰值。强度由坐标、事件种子和经过秒数确定；条带在整个坐标平面周期重复，事件首尾降低一级。

玩家在月海或月球平原开采月岩会扬起半径 16 格、持续 34 秒的局部粉尘。前 6 秒最强，19 秒后只剩轻微沉降。4 格、10 格以外依次衰减，顶盖降低两级。近处连续开采不会逐刻重置扬尘。
- **水星太阳风粒子增强。** 仅在既有 `mercury_deltas` 中的活动事件计算。种子选定方向，等离子体暴露带每 1,024 格重复并以每秒 6 格移动；距带 64、160、288 格分别为峰值、常规、轻微。遮蔽降低一级，地下深度达到 8 格再降低两级。该条带是对水星动态磁层局部粒子沉降的游戏抽象，不代表精确复现磁场足迹或事件预报。返回掩体或深入岩层是可靠的短时对策。

事件只报告暴露等级。光伏、温控、传感器、电池或样品污染等结果由调用方决定；分类器不改天气、区块与库存。[实现：Airless.java](../../common/src/main/java/cn/minerealms/ImmersiveAstra/environment/weather/Airless.java)

### 可复查的 IA 资源条目

- [月球水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/ev/luna_water.json) · [月球氦-3 脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/ev/luna_helium_3.json) · [月球实体矿群系标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/luna.json)
- [水星汞脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/mercury_mercury.json) · [水星氦脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/mercury_helium.json) · [水星实体矿群系标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/mercury.json)

上述 GTCEu 流体矿脉是游戏勘探配置。它们不代表现实中有可直接抽取的液态水、汞或氦湖。

## 金星与火星

本页给金星 `gcyr:venus`、火星 `gcyr:mars` 的环境事件提供现实边界，并记录 IA 现有资源与生态。现实观测和游戏设定分开列；天气数值、地图尺度与生物均是玩法设计，不是行星实测。

### 现实依据与游戏映射

| 地点 | 观测依据 | IA 现有环境与资源 | 生命与虚构边界 |
| --- | --- | --- | --- |
| 火星 | NASA 将火星描述为稀薄、以二氧化碳为主的大气和尘埃世界；地方沙暴有时合并为区域或全球尘暴。2018 年全球尘暴遮蔽地表，机遇号因太阳能不足失联。现代水主要以地下浅层及极区水冰等形式存在，稀薄气压下液态水难以长期留在地表。[NASA 火星资料](https://science.nasa.gov/mars/facts/) · [NASA 火星尘暴与机遇号](https://science.nasa.gov/solar-system/planets/mars/10-things-dust-in-the-wind-on-mars-and-well-beyond/) | `gcyr:martian_wastelands`、`gcyr:martian_canyon_creek`、`gcyr:martian_polar_caps` 使用 `gcyr:martian_rock` 母岩。IA 有赤铁矿、软锰矿实体矿生成；GTCEu 基岩矿脉配置含 `minecraft:water` 与 `gtceu:methane`。这是游戏内可勘探的流体脉，不表示地表存在可流淌的水或甲烷湖。[火星群系与矿物](58-biomes.md#火星--5-群系) · [工业路线](../57-planet-industries.md#在火星装好第一套设备) | 火星驮兽、盐壳虫、洞穴伏击兽以及赤穹城居民、卤地作物均为 IA 虚构生态或人工农业。NASA 未发现火星现存生命的确定证据；原核生命是否曾适居仍是研究问题。NPC 和作物不是对实地生命发现的复现。[NASA 火星资料](https://science.nasa.gov/mars/facts/) · [生态设计](58-encounters.md#16-个地点的内容规划) |
| 金星 | 金星表面约 467°C，地表气压约为地球海平面的 93 倍；厚大气以二氧化碳为主，硫酸云位于大气层中。云顶附近温压比地表温和，但强酸和低水活度仍是生命假说的难点。地表不适宜已知生命。NASA 说明云层中的微生物可能性尚无证据确认。[NASA 金星资料](https://science.nasa.gov/venus/venus-facts/) · [NASA 行星保护：金星](https://sma.nasa.gov/sma-disciplines/planetary-protection) | 地表有 `gcyr:venus_barren_plains`、`gcyr:venus_eroded_plains`；地下由 `immersiveastra:venus_sulfur_caverns`、`immersiveastra:venus_basalt_rifts`、`immersiveastra:venus_nickel_galleries` 分层。IA 的基岩矿脉资源含硫、闪锌矿、黄铁矿、黝铜矿，以及 `gtceu:sulfuric_acid`、`gtceu:sulfur_dioxide` 流体。它们是可勘探矿脉/工业流体，不等同于地表液态酸湖或降雨。[金星群系规划](58-biomes.md#金星--6-群系其中-3-个在地下) · [工业路线](../57-planet-industries.md#其他地点怎么搭) | VenusResident、金星洞穴蝠、鸣廊爬行者与灰烬先知等是游戏原创居民或生物；硫洞热逸气也属于游戏危险设定。地表与已知环境不支持这些生态。云层微生物只可作为待验证的科学问题，不能写成现实发现。[金星生态与遗址](58-encounters.md#16-个地点的内容规划) · [火星与金星实体代码](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/venus/VenusContent.java) |

### 事件玩法

分类器返回 `0` 安全、`1` 轻微、`2` 常规、`3` 峰值。事件种子与玩家坐标、经过秒数一起确定读数；没有随机数调用或逐刻持久状态。调用方传入有效事件时段，事件开头和尾声降低一级。

- **火星扬尘。** 种子从四个轴向/斜向中选一个移动尘暴前缘，前缘每秒走 4 格，平行前缘每 1,440 格重复；强度按距前缘 80、192、384 格分成峰值、常规、轻微三档。峡谷溪谷、潮湿位置各降一级；不露天降两级，地下深度达到 6 格再降一级。这样可在旷野追踪尘墙，也能进峡谷或掩体等待；任意坐标都有可复查的尘带与安全带。强度只描述天气暴露，电量、滤网和视距变化由调用方处理。
- **金星硫酸气溶胶。** 仅在露天的两种既有地表群系中计算移动条带，速度每秒 2 格，平行条带每 1,024 格重复，距条带 40、120、256 格对应峰值、常规、轻微。它是高空硫酸云变化在有限高度世界内的玩法代理，不代表地表正下硫酸雨或制造流体。进有顶空间或地下即避开这项天气。
- **金星地下热逸气。** 仅在硫磺洞穴或玄武裂谷、且采样点标记 `nearVent` 时出现。事件种子安排 240 秒循环：前 24 秒峰值、接下来的 34 秒常规、再 38 秒轻微，其余时间安全；深度达到 18 格增加一级，潮湿处降一级。玩家可离开喷口影响范围，观察脉冲间隔再采样。该热喷流是游戏假设；现实资料支持金星的高温与火山地貌，却没有证明此类洞穴口令式喷气行为。

实现位于 [InnerWorlds.java](../../common/src/main/java/cn/minerealms/ImmersiveAstra/environment/weather/InnerWorlds.java)。空间条带只依赖整数坐标、事件种子和整数时间，查询不建临时对象；天气不会改动既有地形、区块或资源库存。

### 可复查的 IA 资源条目

Forge 主资源树记录了 GTCEu 火星水/甲烷与金星硫酸/二氧化硫流体矿脉，以及相应矿脉材料；实体矿和群系标签给出可采表层与母岩。NeoForge 按项目资源打包规则消费同源配置。

- [火星水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/iv/mars_water.json) · [火星甲烷脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/iv/mars_methane.json) · [火星矿物标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/mars.json)
- [金星硫酸脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/venus_sulfuric_acid.json) · [金星二氧化硫脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/venus_sulfur_dioxide.json) · [金星硫矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/luv/venus_sulfur.json) · [金星矿物标签](../../forge/src/main/resources/data/immersiveastra/tags/worldgen/biome/planet_mining/venus.json)

IA 资源配置体现的是加工和探索玩法。采到水脉不表示现实火星存在稳定地表液态水；采到金星硫酸脉也不表示现实地表存在可泵送的硫酸湖。

## 谷神星与冥王星

本页区分天文观测、IA 现有工业内容和游戏化天气。局地事件频率、强度与持续时间是玩法参数，不用于推断真实天气。

### 谷神星 Ceres

#### 观测事实

NASA Dawn 任务发现，谷神星表面有富碳酸盐和其他盐类的亮斑；Occator 撞击坑的部分盐沉积与地下卤水上涌有关。NASA 也记录过水汽迹象，可能来自近表层冰升华或冰火山活动，具体过程并未由此确认。谷神星富含水冰且有近期地质活动线索，但没有确认持续地表喷泉。[NASA 谷神星事实页](https://science.nasa.gov/dwarf-planets/ceres/facts/) · [Dawn 对亮斑的解释](https://science.nasa.gov/svs/bright-spots/) · [NASA Dawn 谷神星任务资料](https://science.nasa.gov/mission/dawn/science/ceres/)

尚无谷神星生命证据。水冰、盐类和可能的地下卤水用于讨论过去或局部环境，不等于存在生物。

#### IA 资源与生物调查

IA 将水 `minecraft:water` 配置为谷神星 LuV 级流体矿脉，基岩矿物含岩盐与重晶石。现场采样路线使用白斑盐壳、含冰裂隙岩、低压融盐井与结晶回水盘。事件可增加水汽、冰霜读数或盐壳表面变化的情境，但不能直接生成水、盐或基岩矿脉产量。[IA 行星工业与现场采样](../57-planet-industries.md) · [谷神星水矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/ceres_water.json) · [谷神星岩盐矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/luv/ceres_rock_salt.json) · [谷神星重晶石矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/luv/ceres_barite.json)

采样的生物学记录应标注“无已知生命迹象”。可以调查水盐环境、潜在有机物和样品灭菌流程；不能写成谷神星存在原生生物。

#### 游戏天气方案

**虚构扩展：** 谷神星冰裂隙附近的冷蒸汽喷口代表间歇性局地逸气，灵感来自水汽迹象以及冰火山可能性。NASA 没有证实此处存在按短周期喷发的危险地表喷口。游戏中喷口位置按事件种子确定，冰裂区域出现概率较高，盐滩较低；轻微预兆后到达短峰值，再逐渐消散。玩家可移出喷口格区或进入有顶掩体，安全露天工作仍可继续。喷发不会改写地形或凭空生成矿物与流体。

### 冥王星 Pluto

#### 观测事实

新视野号拍摄到氮冰平原、甲烷霜以及薄而以氮为主的大气。冥王星靠近太阳时表面挥发冰升华，大气扩张；远离太阳时大气可能凝结并以霜雪形式回落。氮冰在当地温度下可缓慢流动，形成冰川地貌。[NASA 冥王星事实页](https://science.nasa.gov/dwarf-planets/pluto/facts/) · [NASA 新视野号氮冰川资料](https://science.nasa.gov/blogs/new-horizons/2015/08/10/atmospheric-escape-and-flowing-n2-ice-glaciers-what-resupplies-plutos-nitrogen/)

#### IA 资源与生物调查

现有 IA 配置有冥王星 UV 级氮 `gtceu:nitrogen` 与甲烷 `gtceu:methane` 流体矿脉，以及石英岩、铬铁矿基岩矿脉；工业路线还用到氮霜岩壳、多边冰原、低功耗记录座和封存样品。天气只模拟霜粒附着、局地视距或表面结冰读数，不从空气无成本提取氮气。[IA 行星工业与现场采样](../57-planet-industries.md) · [冥王星氮矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/pluto_nitrogen.json) · [冥王星甲烷矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/pluto_methane.json)

冥王星极冷、稀薄大气和低温液体环境不构成生命发现。没有已确认的地表生命或可供游戏确认为生物样本的观测。

#### 游戏天气方案

**虚构扩展：** 事件控制器以稀薄氮大气的凝结与氮霜沉降为背景，做成局部推进的霜雾带。它不是持续风暴，也不把季节性大气变化压缩成真实时间尺度。露天氮霜平原较容易遇到，脊地地形提供局部弱化；地表下方和完整屋顶可避险。强度先轻后重再减弱，允许玩家离开霜带或躲入掩体。事件不冻结区块、不封锁返程，也不清空玩家库存。

## 木星高轨与土星环

本页记录观测依据、IA 既有作业资源和游戏化风险区域。方块坐标、预警时间与强度是玩法抽象，不映射真实轨道半径或辐射剂量。

### 木星高轨：带电粒子暴露

#### 观测事实

木星有强烈的带电粒子辐射带。NASA 的 Europa Clipper 辐射研究资料把木星粒子辐射场与地球辐射带作数量级比较；Juno 则用专门的屏蔽舱保护敏感电子设备，并通过轨道设计限制最强辐射区内的时间。真实强度会随位置、粒子种类和设备屏蔽变化，不能用一个全轨道常数代表。[NASA Europa Clipper 辐射监测研究](https://science.nasa.gov/mission/europa-clipper/spacecraft-instruments-radiation-monitoring-study/) · [Juno 辐射防护舱](https://www.missionjuno.swri.edu/spacecraft/juno-spacecraft/radiation)

#### IA 资源与生态调查

IA 的木星高轨环境是开放作业区，不登记生物群落。ZPM 级独立流体矿脉提供氢、氦或氪；氪必须单独勘探。高轨采气和氦三级航线构成工业用途，辐射天气不增加气脉产量，也不直接损毁矿点。[IA 行星工业与现场采样](../57-planet-industries.md) · [木星轨道氢](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/jupiter_orbit_hydrogen.json) · [木星轨道氦](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/jupiter_orbit_helium.json) · [木星轨道氪](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/jupiter_orbit_krypton.json)

#### 游戏天气方案

木星高轨在 Y=123 的已有主台、避风舱与返航路线保持可用。游戏把高轨地图中心作为安全驻留区，在其外侧设置两段有限宽度的辐射走廊；它们是为地形坐标设计的空间，不是精确磁场图。走廊中的风险随坐标和事件种子分块变化，有安全缝隙，并在事件内经历轻微、增强、峰值和消退阶段。玩家可以返回中心、横向离开粒子带、升降离开高度窗，或进入密封舱与屏蔽掩体。短时粒子噪声读数不扣除资源、不造成永久设备损坏。未屏蔽露天区才受影响。

### 土星环：冰粒密集段

#### 观测事实

卡西尼观测表明，土星主环以水冰颗粒为主，颗粒从细尘到巨石大小不等；稀薄 E 环的大量物质来自土卫二羽流。任务设计会避开环平面中较密集、较大的粒子区域，因为撞击会危及航天器。[NASA 卡西尼环系综述](https://science.nasa.gov/mission/cassini/science/rings/) · [NASA 卡西尼常见问题：环粒范围](https://science.nasa.gov/mission/cassini/faq/)

#### IA 资源与生态调查

土星环没有 IA 注册生物群系。现有 UV 级水流体矿脉和磁铁矿基岩脉用于洁净冰粒与采样加工路线；这些资源来自既有矿脉或回收设备，天气不凭空生成水或磁铁矿。[IA 土星环水矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/saturn_rings_water.json) · [IA 土星环磁铁矿](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/uv/saturn_rings_magnetite.json) · [IA 行星工业与现场采样](../57-planet-industries.md)

#### 游戏天气方案

土星环的原始 Y=123 着陆台、长栈桥与返航位置保持安全。程序化冰碎片的三条生成弧（圆心 `(0, -512)`，径向约 553–566、581–603、626–647 格）形成有限的危险带；实现沿这些现有曲线取稍宽的走廊，并在稀疏区保留间隙。风险只在碎片高度附近出现，强度按坐标和事件种子移动，在峰值前后保留离开的时间。玩家可离开弧带、沿径向进入空档，或升降数格避开碎片层。密封舱与屏蔽面由上层暴露判定保护；环影与碎屑天气不制造持续冲击、地形改写或可重复免费采冰。

两处轨道作业区均没有可采样的原生生命记录。遥测、粒子和冰屑样品作为非生命环境观测处理，不代表存在生物。

## 木卫一与木卫二

本文为 IA 行星天气的研究与实现记录。NASA 观测描述真实天体；方块范围、事件持续时间和返回的 0–3 强度是游戏参数，不能读作真实灾害频率或地质尺度。天气只读当前位置与事件种子，不改写地形，也不把木星磁层辐射混入地表喷流或冰震判定。

### 研究依据

#### 木卫一：潮汐驱动的火山与喷流

木卫一是太阳系火山活动最强的天体之一，已观测到数百座火山。木星与欧罗巴、木卫三之间的共振使木卫一轨道保持偏心，反复的潮汐形变在内部生热。NASA 记录了高达数百公里的熔岩喷泉和由二氧化硫主导的稀薄大气；逃逸物质还会被木星磁场电离并补给等离子体环。[NASA：木卫一事实页](https://science.nasa.gov/jupiter/jupiter-moons/io/facts/)

喷出物的熔融成分仍有不确定性：硫及其化合物可以解释表面色彩，硅酸盐熔岩则能解释一些推算温度。设计可以使用已知的硫与二氧化硫资源，但不应把每次喷发都写成纯硫熔岩，也不应在全星球铺设持续热浪。木卫一几乎没有水，持续火山活动和强辐射也使已知生命形式不太可能存在；因此调查重点应是无机挥发物和火山沉积，而非预设当地有生物。

#### 木卫二：冰壳裂带、盐水海洋与生命宜居性问题

伽利略号磁场测量支持冰壳下存在导电液层，盐水全球海洋是目前最有力的解释之一，但内部海洋尚未被直接确认。木卫二表面有长裂带、脊和混沌地貌；裂带附近的红褐色物质成分仍不确定，可能含盐类与硫化合物。哈勃等观测提供水汽和可能羽流的线索，但“水汽被探测到”并不等于已确认稳定的海洋喷泉。[NASA：木卫二事实页](https://science.nasa.gov/jupiter/jupiter-moons/europa/europa-facts/) · [NASA：Europa Clipper 常见问题](https://science.nasa.gov/mission/europa-clipper/mission-faq/)

2026 年 NASA 对伽利略近红外旧数据的新分析报告了裂隙附近的含氨化合物信号；论文将其解释为值得后续核查的地质与宜居性线索，尚非生命证据。NASA 说明 Europa Clipper 的目标是评估地下环境是否可能支持生命，而不是直接探测生命；按当前任务资料，探测器预计于 2030 年到达木星系。[NASA：伽利略数据中的木卫二含氨化合物](https://science.nasa.gov/blogs/science-news/2026/01/29/nasas-galileo-mission-points-to-ammonia-at-europa-recent-study-shows/) · [NASA：Europa Clipper 常见问题](https://science.nasa.gov/mission/europa-clipper/mission-faq/)

强辐射主要是木星系的空间环境与地表暴露问题，已在总体空间天气研究中另列。本文木卫二专门处理**虚构的局地冰震事件**，不把它描述成已观测到的固定周期喷泉或经常发生的破坏性地震。

### IA 已有资源与现场调查

实现与配方的基线来自双端共享行星工艺和 Forge 资源；NeoForge 会从对应主资源目录打包数据。实体矿以 `geo_io_02`、`geo_europa_02` 为母岩，GT 基岩流体脉则是独立的分层勘探系统。

| 地点 | 已登记的游戏资源 | 现场采样与工业路线 | 现实对应及边界 |
| --- | --- | --- | --- |
| 木卫一 `immersiveastra:io` | 实体硫矿、辉铜矿；ZPM 级虚拟流体脉为 GTCEu 二氧化硫（权重 85）和硫酸（权重 15） | 地质材料 `geo_io_01` 硫帘凝壳、`geo_io_02` 多孔热玄岩；调查链可加工硫系样本，热泉测签、余热虹吸井与热震陶芯服务现场作业 | 二氧化硫是已知主要大气成分，硫化学与火山学相关。游戏硫酸脉、实体矿的丰度、具体含矿层和可开采性是配方及世界生成设定，不代表已直接勘探的矿床。 |
| 木卫二 `immersiveastra:europa` | 实体岩盐、菱镁矿；ZPM 级虚拟水脉登记为 `minecraft:water` | `geo_europa_01` 条纹蓝冰、`geo_europa_02` 夹盐冰脉；压平衡采样闸、冰隙深度带、分层冰芯管、止回隔膜和密封水样盒构成调查路线 | 水冰表面与盐水海洋假说有现实依据。游戏水脉是 GT 勘探抽象，不能证明地表存在可流动淡水；冰芯、盐矿和指定产率是玩法资源。冰下水域与水压调查应明确标为尚待实现的玩法。 |

数据入口：[SurveySite 与采样等级](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/SurveySite.java) · [共享行星工艺](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/PlanetProcess.java) · [木卫一流体脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/io_sulfur_dioxide.json) · [木卫二水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/europa_water.json) · [木卫一实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/io_sulfur_ore.json) · [木卫二实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/europa_salt_ore.json)

#### 生物学调查与虚构内容

现实调查先回答“样本里有什么化学物质、样品是否受地球污染”，再讨论生命可能性。建议木卫一记录喷口附近与背风冷壳上的二氧化硫霜、硫化物和沉积差异，放入密封样盒并带现场空白对照；结果属于火山化学，不应作为生物痕迹。木卫二可从裂带取冰芯，成对记录盐类、含氨化合物、氧化剂及有机分子信号，设置器具空白、密封转运和重复复测。单项有机物或氨信号都不能证明生命。

游戏图鉴可以把木卫二成果命名为“潜在宜居性与生物标志物筛查”，仅记录未确认线索和测量置信度；除非明确采用科幻设定，不宣称发现真实外星生命。木卫一的釉脊伏虫是研究文档里的**虚构**遭遇生物，木卫二滤鳃兽是**虚构**的冰下生物构想，不是 NASA 观测或现有自然生成生物。相关场景规划见[生物与遭遇研究](58-encounters.md)。

### 事件判定：`Jovian.intensity`

`Jovian` 是无世界状态的 Java 17 纯函数；输入为 `Exposure` 中的整数坐标、事件已过秒数、总时长、带符号种子、群系路径、湿润、天空暴露、距表面的深度和喷口距离标志。未知行星、群系、空输入或无效时间返回 0。没有逐刻随机数、区块写入或每次调用创建集合；同一事件种子和位置在 Forge / NeoForge 得到同一结果。

| 事件 | 空间与时间分布 | 掩护、强度与应对 |
| --- | --- | --- |
| 木卫一火山羽流 | 仅 `io_caldera`、`io_sulfur_flats` 和旧键 `io` 参与。每个 256 格平面分区按种子确定一处喷口方位；落灰沿一个基数方向形成扇形弹道沉积带。喷口近处空间等级为 3，扇带中轴为 2、边缘为 1。时间峰值在事件中点附近，种子可将峰值平移 ±4 个百分点；距峰值 7、17、29 个百分点内依次为 3、2、1，再归零。`io_sulfur_flats` 上限为 2。 | 无天空直曝或深度至少 3 格时安全；挖入 1–2 格削弱强度。远离喷口并躲进有顶的玄岩掩体可等羽流通过，开阔地按扇向绕行。短时沉积不永久改写地貌。 |
| 木卫二局地冰震 | 仅 `europa_fractures`、`europa_ice_plain` 和旧键 `europa` 参与。种子选择裂缝走向及偏移，裂线间距为 192 格；前沿沿另一轴在事件时长内移动 512 格并循环。裂带附近空间等级按离裂线 5、13、25 格分层为 3、2、1；冰原和旧群系仅在距种子裂线 7 格内给 1。波前距离不超过 20、52、104 格时分别给 3、2、1。最终取空间与波前等级较低者。 | 深度至少 8 格时安全；湿润、无直露天空或浅切沟会逐级削弱冰面崩裂与抛冰风险。玩家可离开裂线、进入有承压支护的掩体，或暂停冰芯钻进，待事件结束复位采样闸。冰震本身是游戏假设。 |

这里的间距、波前速度、危险窗口和 0–3 强度都是玩法尺度，不对应木卫表面实际裂缝公里级宽度、真实震级、发生概率或地震波速度。具体生命、设备或方块效果由天气接入层解释强度，不能把 3 当作现实伤害量。

### 对照资料

- [NASA：木卫一事实页](https://science.nasa.gov/jupiter/jupiter-moons/io/facts/)
- [NASA：木卫二事实页](https://science.nasa.gov/jupiter/jupiter-moons/europa/europa-facts/)
- [NASA：Europa Clipper 任务常见问题](https://science.nasa.gov/mission/europa-clipper/mission-faq/)
- [NASA：伽利略旧数据中的木卫二含氨化合物分析](https://science.nasa.gov/blogs/science-news/2026/01/29/nasas-galileo-mission-points-to-ammonia-at-europa-recent-study-shows/)
- [IA：轨道与地表空间天气提案](space-weather-and-hazards.md)
- [IA：地貌与采样区提案](58-biomes.md)
- [IA：生物与遭遇规划](58-encounters.md)

## 土卫六与土卫二

本页把已观测事实、IA 现有工业配置和游戏天气方案分开记录。强度与周期是玩法参数，不是天体物理模型。

### 土卫六 Titan

#### 观测事实

NASA 资料显示，土卫六的大气主要由氮组成，含少量甲烷；地表温度约 −179°C。甲烷和乙烷在当地温度下能以液体存在，观测与卡西尼—惠更斯任务资料支持云、雨、河道、湖泊和蒸发组成的烃循环。地表还存在由烃类颗粒组成的广阔沙丘。NASA 尚未发现土卫六生命；其复杂有机化学和液态烃环境只说明值得研究，不能当作生命证据。[NASA 土卫六资料](https://science.nasa.gov/saturn/moons/titan/facts/) · [NASA 土卫六与前生物化学研究](https://science.nasa.gov/science-research/planetary-science/astrobiology/path-toward-protocells-on-titan/)

#### IA 资源与生物调查

现有 IA 工业配置把甲烷 `gtceu:methane` 和乙烷 `gtceu:ethane` 放在土卫六 UV 级流体矿脉中；文档明确低地没有可直接舀取的液态海。基岩矿脉含煤与菱镁矿，地表采样路线围绕橙雾砂层、烃浸冰岩、分馏换热段与深冷阀芯。天气不能替玩家灌入这些流体，也不应让暴雨变成免费资源来源。[IA 行星工业与现场采样](../57-planet-industries.md) · [土卫六甲烷矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/titan_methane.json) · [土卫六乙烷矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/titan_ethane.json)

NASA 讨论过土卫六的前生物化学，也提出液态甲烷环境可能适合与地球生命不同的假想生命，但目前没有生命发现。游戏中的生物分析只能表达研究问题或样本标签，不应写成已确认的本地生物。

#### 游戏天气方案

甲烷雨是有观测依据的天气类型；游戏把它简化成受事件种子控制、随时间移动的局部阵雨。雨只影响露天玩家：躲进建筑或地下、移出局地雨区，雨停后可以继续作业。烃浸岸阶与旧版 `titan` 群系更容易出现湿滑雨段，暗沙丘的暴露较轻。

**虚构扩展：** 局地甲烷冷喷口按确定性短脉冲模拟冰火山式喷发。这不是已确认的土卫六地表间歇泉，也不代表 NASA 已确定大气甲烷的补给源。喷发只在受影响的低地 vent 区间出现；玩家可看提示后离开喷口范围或进入有顶掩体。无氧环境不产生火焰，也不永久改写地形或库存。

### 土卫二 Enceladus

#### 观测事实

卡西尼观测到南极“虎纹”裂隙喷出水蒸气和冰粒。羽流样品含水、盐、二氧化碳和有机物等；证据支持冰壳下存在全球盐水海洋，并指向海底岩水相互作用及可能的热液活动。韦布 2022 年观测的水汽羽流延伸超过土卫二直径的 20 倍，部分水汽进入土星的环状物质环境。[NASA 土卫二资料](https://science.nasa.gov/saturn/moons/enceladus/) · [韦布羽流与环面观测](https://science.nasa.gov/asset/webb/enceladus-torus-and-plume/) · [NASA 对羽流样品的回顾](https://science.nasa.gov/missions/cassini/the-moon-with-the-plume/)

这些发现使土卫二成为宜居环境研究目标，但没有发现生命。羽流中有生命所需的部分化学成分，并不等于检测到了生物活动。

#### IA 资源与生物调查

现有 IA 配置将水 `minecraft:water` 和氨 `gtceu:ammonia` 设为 UV 级独立流体矿脉，并以方钠石、盐作为基岩矿物。现场采样设计包含喷霜冰壳、羽流沉积脊、盐粒薄片与分段捕集芯。地表喷流可以为读数、时标和避险提供情境；资源仍由已配置矿脉和采样配方提供，不让天气无成本产出水、氨或盐。[IA 行星工业与现场采样](../57-planet-industries.md) · [土卫二水矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/enceladus_water.json) · [土卫二氨矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/enceladus_ammonia.json)

生物调查保持为“潜在宜居性”与污染控制：收集喷出物用于非生命化学分析，隔离样品以避免地球微生物污染。没有游戏内确认生命或原生生物群落。

#### 游戏天气方案

虎纹裂隙带和旧版 `enceladus` 群系模拟局地冰晶喷流。风暴单元随时间和坐标移动，喷口脉冲有轻微预兆、峰值和消退阶段；远离 `nearVent` 区域或躲到遮蔽处可避开峰值。羽流沉积脊与雪原仅偶发轻微冰粒沉积。这里的短周期强度、具体喷口位置和玩家尺度危害都是游戏抽象；真实羽流是观测事实，但此实现不声称复现其精确潮汐周期或喷射剂量。

## 木卫三与巴纳德 C

本文记录木卫三磁扰与 IA 虚构行星巴纳德 C 的墨潮事件。NASA 页面是木卫三现实依据；巴纳德 C 的地貌、环境、矿脉和天气均为模组设定。游戏中 0–3 的强度、方块间距和事件时长只用于玩法，不能当作现实灾害率或物理量。

### 研究依据与边界

#### 木卫三：双重磁场与极光带

伽利略号确认木卫三具有卫星中已知的独立内禀磁场和磁层。它同时处于木星磁场中；哈勃对极光带摆动的观测支持木星磁场变化会影响木卫三局地磁环境，也为地下盐水海洋提供证据。木星系的带电粒子会轰击木卫三极区冰面。这里的天气事件只表示磁场和极光读数短时偏移，不等于地表热风或直接伤害。[NASA：木卫三事实页](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/facts/) · [NASA：木卫三探测史](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/exploration/) · [NASA：木星磁层](https://science.nasa.gov/jupiter/jupiter-facts/)

Juno 的红外观测报告在木卫三表面观察到矿物盐和有机化合物。它们是表层成分记录，不是生命迹象；目前没有确认木卫三存在生命。地下海洋有宜居性研究价值，但海洋结构、盐度和生命问题仍待进一步探测。[NASA：木卫三表面盐类与有机物](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/) · [NASA：Ganymede 的红外观测](https://science.nasa.gov/resource/ganymede-in-infrared-juno/)

#### 巴纳德 C：模组世界设定

`immersiveastra:barnarda_c`、乳光渗流层、未知液体及墨潮都是 IA 的虚构内容。不得将其当作已发现的真实行星或真实流体。当前文档把未知液相做成独立 UV 基岩脉和密封样瓶；地表不会因为天气事件凭空产生可搬运的流体。[IA：行星环境资料与虚构天体声明](../58-planet-environment.md) · [IA：巴纳德 C 工业路线](../57-planet-industries.md#巴纳德-c-的不明液体)

“墨潮”是游戏化的局地液相涌动：乳光渗沟会有受种子控制的潮锋推进，干地先收到弱接近提示，湿地的信号更强。此机制不宣称对应任何现实天体上的潮汐、潮汐锁定液体、已知生命或真实生态。

### IA 已有资源与生物调查

| 地点 | 游戏内资源与样品 | 调查玩法 | 现实边界 |
| --- | --- | --- | --- |
| 木卫三 `immersiveastra:ganymede` | 实体铬铁矿、磁铁矿；ZPM 级虚拟流体脉为水和氩；`geo_ganymede_01` 磁纹角砾岩、`geo_ganymede_02` 古沟冰层；三向校磁柱、磁偏仪刻盘、定向磁砂、交错叠芯和低噪声接收片 | 磁扰时用三个校磁柱彼此交叉复测，把磁偏标为低可信度，转用可见地标或非磁航向返程。表层冰、暗色物和盐类分别封装，并做空白样与污染记录；任何有机物读数只列化学成分，不登记为生物。 | 有内禀磁场、极光、冰面、海洋证据以及 Juno 的盐类和有机物观测。IA 的矿种、矿量、设备与样品配方是玩法抽象。 |
| 巴纳德 C `immersiveastra:barnarda_c` | 实体重晶石、方铅矿；UV 级虚拟流体脉为 `immersiveastra:barnard_c_unknown_liquid` 与氩；`geo_barnarda_c_01` 墨潮沉积岩、`geo_barnarda_c_02` 乳光渗流层；墨潮取样签、未知液相样瓶、辉纹分离片、异相记录匣 | 比较干态、湿态与封存对照样品的光谱响应和相态变化。任何随温度、光照或流速变化的“辉膜”信号均标为模组虚构实验材料的异常响应；设置空白容器，不能单凭周期或发光认定生命。 | 该地点与未知液体没有现实观测依据。采样对象、流体化学、墨潮、辉膜和所有生物结果都是游戏设定。 |

现有资源入口：[SurveySite / 行星档位](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/SurveySite.java) · [共享行星工艺](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/PlanetProcess.java) · [木卫三水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/ganymede_water.json) · [巴纳德 C 未知液体脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/barnarda_c_barnard_c_unknown_liquid.json) · [木卫三实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/ganymede_chromite_ore.json) · [巴纳德 C 实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/barnarda_c_barite_ore.json)

生态剧情也要保持来源清楚：木卫三的拾磁机和巴纳德 C 的辉膜观察所属于 IA 的遭遇设计；若实现辉膜，它只是一种虚构的样品行为，不是木卫三或巴纳德恒星系生命发现。[IA：行星生物与遭遇规划](58-encounters.md)

### 事件判定：`OuterWorlds.intensity`

`OuterWorlds` 是无世界状态的 Java 17 纯函数。相同位置、群系和 `phase` 种子在 Forge 与 NeoForge 返回相同值；无效时刻、未知天体或不支持的群系返回 0。判定用整数坐标与固定哈希，没有逐 tick 随机数、地形改写或每次调用新建集合。

| 事件 | 空间与时间变化 | 可读线索与对策 |
| --- | --- | --- |
| 木卫三磁扰 | 只作用于 `ganymede_aurora_belt`、`ganymede_old_crust` 与旧键 `ganymede`。种子选择 X 或 Z 为横向轴和带偏移；一条磁活动带在事件持续时间内横移 512 格，并按 512 格坐标周期循环。极光带离活动带 8、20、38 格内空间等级为 3、2、1；旧壳和旧群系只在 12 格内出现 1。强度脉冲以事件中段为中心，随种子偏移 ±4 个百分点，距中心 9、21、34 个百分点内的时间等级为 3、2、1；最终取空间和时间等级较低值。 | 由磁偏刻度、相位接收读数漂移和天空极光方向表现。磁场会穿过普通岩层、液体和屋顶，所以躲进室内不消除读数偏差；等活动带移走、交叉校准或改用地标方位。该强度不是粒子辐射剂量，辐射仍按木星系空间环境单独处理。 |
| 巴纳德 C 墨潮 | 只作用于 `barnarda_c_seep`、`barnarda_c_highlands` 和旧键 `barnarda_c`。种子选择 X/Z 横向轴和相态潮锋偏移；潮锋在事件中横移 256 格，并以 256 格坐标周期循环。距潮锋 12、32、64 格内基础等级为 3、2、1。潮湿时再加一级、最高为 3；干地仅给一级前兆。高地上限 1，旧群系上限 2。屋顶减一级，浅处置地或避开地表，并从渗沟撤到高处可减轻暴露；深度至少 4 格时为 0。 | 渗沟的液面/光泽、沉积边线和取样槽相位读数可以作预兆。天气只给风险值，不向地面写入未知液体；设备用密封取样与干燥高台等待下一窗口。所有潮汐视觉和液相反应都是虚构玩法。 |

所有距离、带宽、横移长度和 0–3 等级都是方块尺度的玩法参数，不代表真实磁层尺寸、木卫三极光高度、 Barnard C 地貌或任何已测流体速度。磁扰不应伤害玩家或破坏方块；墨潮可触发短暂沉积或采样暂停，但不应永久改写地形、生成无限液体或产生维修账单。

### 参考资料

- [NASA：木卫三事实页](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/facts/)
- [NASA：木卫三探测史与磁层](https://science.nasa.gov/jupiter/jupiter-moons/ganymede/exploration/)
- [NASA：木星磁层与辐射环境](https://science.nasa.gov/jupiter/jupiter-facts/)
- [NASA：Juno 对木卫三的红外观测](https://science.nasa.gov/resource/ganymede-in-infrared-juno/)
- [IA：外行星与墨潮天气提案](space-weather-and-hazards.md)
- [IA：群系和采样区清单](58-biomes.md)
- [IA：遭遇和虚构生物规划](58-encounters.md)
