# 土卫六与土卫二天气和危险

本页把已观测事实、IA 现有工业配置和游戏天气方案分开记录。强度与周期是玩法参数，不是天体物理模型。

## 土卫六 Titan

### 观测事实

NASA 资料显示，土卫六的大气主要由氮组成，含少量甲烷；地表温度约 −179°C。甲烷和乙烷在当地温度下能以液体存在，观测与卡西尼—惠更斯任务资料支持云、雨、河道、湖泊和蒸发组成的烃循环。地表还存在由烃类颗粒组成的广阔沙丘。NASA 尚未发现土卫六生命；其复杂有机化学和液态烃环境只说明值得研究，不能当作生命证据。[NASA 土卫六资料](https://science.nasa.gov/saturn/moons/titan/facts/) · [NASA 土卫六与前生物化学研究](https://science.nasa.gov/science-research/planetary-science/astrobiology/path-toward-protocells-on-titan/)

### IA 资源与生物调查

现有 IA 工业配置把甲烷 `gtceu:methane` 和乙烷 `gtceu:ethane` 放在土卫六 UV 级流体矿脉中；文档明确低地没有可直接舀取的液态海。基岩矿脉含煤与菱镁矿，地表采样路线围绕橙雾砂层、烃浸冰岩、分馏换热段与深冷阀芯。天气不能替玩家灌入这些流体，也不应让暴雨变成免费资源来源。[IA 行星工业与现场采样](../57-planet-industries.md) · [土卫六甲烷矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/titan_methane.json) · [土卫六乙烷矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/titan_ethane.json)

NASA 讨论过土卫六的前生物化学，也提出液态甲烷环境可能适合与地球生命不同的假想生命，但目前没有生命发现。游戏中的生物分析只能表达研究问题或样本标签，不应写成已确认的本地生物。

### 游戏天气方案

甲烷雨是有观测依据的天气类型；游戏把它简化成受事件种子控制、随时间移动的局部阵雨。雨只影响露天玩家：躲进建筑或地下、移出局地雨区，雨停后可以继续作业。烃浸岸阶与旧版 `titan` 群系更容易出现湿滑雨段，暗沙丘的暴露较轻。

**虚构扩展：** 局地甲烷冷喷口按确定性短脉冲模拟冰火山式喷发。这不是已确认的土卫六地表间歇泉，也不代表 NASA 已确定大气甲烷的补给源。喷发只在受影响的低地 vent 区间出现；玩家可看提示后离开喷口范围或进入有顶掩体。无氧环境不产生火焰，也不永久改写地形或库存。

## 土卫二 Enceladus

### 观测事实

卡西尼观测到南极“虎纹”裂隙喷出水蒸气和冰粒。羽流样品含水、盐、二氧化碳和有机物等；证据支持冰壳下存在全球盐水海洋，并指向海底岩水相互作用及可能的热液活动。韦布 2022 年观测的水汽羽流延伸超过土卫二直径的 20 倍，部分水汽进入土星的环状物质环境。[NASA 土卫二资料](https://science.nasa.gov/saturn/moons/enceladus/) · [韦布羽流与环面观测](https://science.nasa.gov/asset/webb/enceladus-torus-and-plume/) · [NASA 对羽流样品的回顾](https://science.nasa.gov/missions/cassini/the-moon-with-the-plume/)

这些发现使土卫二成为宜居环境研究目标，但没有发现生命。羽流中有生命所需的部分化学成分，并不等于检测到了生物活动。

### IA 资源与生物调查

现有 IA 配置将水 `minecraft:water` 和氨 `gtceu:ammonia` 设为 UV 级独立流体矿脉，并以方钠石、盐作为基岩矿物。现场采样设计包含喷霜冰壳、羽流沉积脊、盐粒薄片与分段捕集芯。地表喷流可以为读数、时标和避险提供情境；资源仍由已配置矿脉和采样配方提供，不让天气无成本产出水、氨或盐。[IA 行星工业与现场采样](../57-planet-industries.md) · [土卫二水矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/enceladus_water.json) · [土卫二氨矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/enceladus_ammonia.json)

生物调查保持为“潜在宜居性”与污染控制：收集喷出物用于非生命化学分析，隔离样品以避免地球微生物污染。没有游戏内确认生命或原生生物群落。

### 游戏天气方案

虎纹裂隙带和旧版 `enceladus` 群系模拟局地冰晶喷流。风暴单元随时间和坐标移动，喷口脉冲有轻微预兆、峰值和消退阶段；远离 `nearVent` 区域或躲到遮蔽处可避开峰值。羽流沉积脊与雪原仅偶发轻微冰粒沉积。这里的短周期强度、具体喷口位置和玩家尺度危害都是游戏抽象；真实羽流是观测事实，但此实现不声称复现其精确潮汐周期或喷射剂量。
