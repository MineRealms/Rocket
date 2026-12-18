# 木卫一与木卫二的地表天气研究

本文为 IA 行星天气的研究与实现记录。NASA 观测描述真实天体；方块范围、事件持续时间和返回的 0–3 强度是游戏参数，不能读作真实灾害频率或地质尺度。天气只读当前位置与事件种子，不改写地形，也不把木星磁层辐射混入地表喷流或冰震判定。

## 研究依据

### 木卫一：潮汐驱动的火山与喷流

木卫一是太阳系火山活动最强的天体之一，已观测到数百座火山。木星与欧罗巴、木卫三之间的共振使木卫一轨道保持偏心，反复的潮汐形变在内部生热。NASA 记录了高达数百公里的熔岩喷泉和由二氧化硫主导的稀薄大气；逃逸物质还会被木星磁场电离并补给等离子体环。[NASA：木卫一事实页](https://science.nasa.gov/jupiter/jupiter-moons/io/facts/)

喷出物的熔融成分仍有不确定性：硫及其化合物可以解释表面色彩，硅酸盐熔岩则能解释一些推算温度。设计可以使用已知的硫与二氧化硫资源，但不应把每次喷发都写成纯硫熔岩，也不应在全星球铺设持续热浪。木卫一几乎没有水，持续火山活动和强辐射也使已知生命形式不太可能存在；因此调查重点应是无机挥发物和火山沉积，而非预设当地有生物。

### 木卫二：冰壳裂带、盐水海洋与生命宜居性问题

伽利略号磁场测量支持冰壳下存在导电液层，盐水全球海洋是目前最有力的解释之一，但内部海洋尚未被直接确认。木卫二表面有长裂带、脊和混沌地貌；裂带附近的红褐色物质成分仍不确定，可能含盐类与硫化合物。哈勃等观测提供水汽和可能羽流的线索，但“水汽被探测到”并不等于已确认稳定的海洋喷泉。[NASA：木卫二事实页](https://science.nasa.gov/jupiter/jupiter-moons/europa/europa-facts/) · [NASA：Europa Clipper 常见问题](https://science.nasa.gov/mission/europa-clipper/mission-faq/)

2026 年 NASA 对伽利略近红外旧数据的新分析报告了裂隙附近的含氨化合物信号；论文将其解释为值得后续核查的地质与宜居性线索，尚非生命证据。NASA 说明 Europa Clipper 的目标是评估地下环境是否可能支持生命，而不是直接探测生命；按当前任务资料，探测器预计于 2030 年到达木星系。[NASA：伽利略数据中的木卫二含氨化合物](https://science.nasa.gov/blogs/science-news/2026/01/29/nasas-galileo-mission-points-to-ammonia-at-europa-recent-study-shows/) · [NASA：Europa Clipper 常见问题](https://science.nasa.gov/mission/europa-clipper/mission-faq/)

强辐射主要是木星系的空间环境与地表暴露问题，已在总体空间天气研究中另列。本文木卫二专门处理**虚构的局地冰震事件**，不把它描述成已观测到的固定周期喷泉或经常发生的破坏性地震。

## IA 已有资源与现场调查

实现与配方的基线来自双端共享行星工艺和 Forge 资源；NeoForge 会从对应主资源目录打包数据。实体矿以 `geo_io_02`、`geo_europa_02` 为母岩，GT 基岩流体脉则是独立的分层勘探系统。

| 地点 | 已登记的游戏资源 | 现场采样与工业路线 | 现实对应及边界 |
| --- | --- | --- | --- |
| 木卫一 `immersiveastra:io` | 实体硫矿、辉铜矿；ZPM 级虚拟流体脉为 GTCEu 二氧化硫（权重 85）和硫酸（权重 15） | 地质材料 `geo_io_01` 硫帘凝壳、`geo_io_02` 多孔热玄岩；调查链可加工硫系样本，热泉测签、余热虹吸井与热震陶芯服务现场作业 | 二氧化硫是已知主要大气成分，硫化学与火山学相关。游戏硫酸脉、实体矿的丰度、具体含矿层和可开采性是配方及世界生成设定，不代表已直接勘探的矿床。 |
| 木卫二 `immersiveastra:europa` | 实体岩盐、菱镁矿；ZPM 级虚拟水脉登记为 `minecraft:water` | `geo_europa_01` 条纹蓝冰、`geo_europa_02` 夹盐冰脉；压平衡采样闸、冰隙深度带、分层冰芯管、止回隔膜和密封水样盒构成调查路线 | 水冰表面与盐水海洋假说有现实依据。游戏水脉是 GT 勘探抽象，不能证明地表存在可流动淡水；冰芯、盐矿和指定产率是玩法资源。冰下水域与水压调查应明确标为尚待实现的玩法。 |

数据入口：[SurveySite 与采样等级](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/SurveySite.java) · [共享行星工艺](../../common/src/main/java/cn/minerealms/ImmersiveAstra/planetary/shared/PlanetProcess.java) · [木卫一流体脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/io_sulfur_dioxide.json) · [木卫二水脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/europa_water.json) · [木卫一实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/io_sulfur_ore.json) · [木卫二实体矿](../../forge/src/main/resources/data/immersiveastra/worldgen/placed_feature/planet_mining/europa_salt_ore.json)

### 生物学调查与虚构内容

现实调查先回答“样本里有什么化学物质、样品是否受地球污染”，再讨论生命可能性。建议木卫一记录喷口附近与背风冷壳上的二氧化硫霜、硫化物和沉积差异，放入密封样盒并带现场空白对照；结果属于火山化学，不应作为生物痕迹。木卫二可从裂带取冰芯，成对记录盐类、含氨化合物、氧化剂及有机分子信号，设置器具空白、密封转运和重复复测。单项有机物或氨信号都不能证明生命。

游戏图鉴可以把木卫二成果命名为“潜在宜居性与生物标志物筛查”，仅记录未确认线索和测量置信度；除非明确采用科幻设定，不宣称发现真实外星生命。木卫一的釉脊伏虫是研究文档里的**虚构**遭遇生物，木卫二滤鳃兽是**虚构**的冰下生物构想，不是 NASA 观测或现有自然生成生物。相关场景规划见[生物与遭遇研究](58-encounters.md)。

## 事件判定：`Jovian.intensity`

`Jovian` 是无世界状态的 Java 17 纯函数；输入为 `Exposure` 中的整数坐标、事件已过秒数、总时长、带符号种子、群系路径、湿润、天空暴露、距表面的深度和喷口距离标志。未知行星、群系、空输入或无效时间返回 0。没有逐刻随机数、区块写入或每次调用创建集合；同一事件种子和位置在 Forge / NeoForge 得到同一结果。

| 事件 | 空间与时间分布 | 掩护、强度与应对 |
| --- | --- | --- |
| 木卫一火山羽流 | 仅 `io_caldera`、`io_sulfur_flats` 和旧键 `io` 参与。每个 256 格平面分区按种子确定一处喷口方位；落灰沿一个基数方向形成扇形弹道沉积带。喷口近处空间等级为 3，扇带中轴为 2、边缘为 1。时间峰值在事件中点附近，种子可将峰值平移 ±4 个百分点；距峰值 7、17、29 个百分点内依次为 3、2、1，再归零。`io_sulfur_flats` 上限为 2。 | 无天空直曝或深度至少 3 格时安全；挖入 1–2 格削弱强度。远离喷口并躲进有顶的玄岩掩体可等羽流通过，开阔地按扇向绕行。短时沉积不永久改写地貌。 |
| 木卫二局地冰震 | 仅 `europa_fractures`、`europa_ice_plain` 和旧键 `europa` 参与。种子选择裂缝走向及偏移，裂线间距为 192 格；前沿沿另一轴在事件时长内移动 512 格并循环。裂带附近空间等级按离裂线 5、13、25 格分层为 3、2、1；冰原和旧群系仅在距种子裂线 7 格内给 1。波前距离不超过 20、52、104 格时分别给 3、2、1。最终取空间与波前等级较低者。 | 深度至少 8 格时安全；湿润、无直露天空或浅切沟会逐级削弱冰面崩裂与抛冰风险。玩家可离开裂线、进入有承压支护的掩体，或暂停冰芯钻进，待事件结束复位采样闸。冰震本身是游戏假设。 |

这里的间距、波前速度、危险窗口和 0–3 强度都是玩法尺度，不对应木卫表面实际裂缝公里级宽度、真实震级、发生概率或地震波速度。具体生命、设备或方块效果由天气接入层解释强度，不能把 3 当作现实伤害量。

## 对照资料

- [NASA：木卫一事实页](https://science.nasa.gov/jupiter/jupiter-moons/io/facts/)
- [NASA：木卫二事实页](https://science.nasa.gov/jupiter/jupiter-moons/europa/europa-facts/)
- [NASA：Europa Clipper 任务常见问题](https://science.nasa.gov/mission/europa-clipper/mission-faq/)
- [NASA：伽利略旧数据中的木卫二含氨化合物分析](https://science.nasa.gov/blogs/science-news/2026/01/29/nasas-galileo-mission-points-to-ammonia-at-europa-recent-study-shows/)
- [IA：轨道与地表空间天气提案](space-weather-and-hazards.md)
- [IA：地貌与采样区提案](58-biomes.md)
- [IA：生物与遭遇规划](58-encounters.md)
