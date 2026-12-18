# 谷神星与冥王星天气和危险

本页区分天文观测、IA 现有工业内容和游戏化天气。局地事件频率、强度与持续时间是玩法参数，不用于推断真实天气。

## 谷神星 Ceres

### 观测事实

NASA Dawn 任务发现，谷神星表面有富碳酸盐和其他盐类的亮斑；Occator 撞击坑的部分盐沉积与地下卤水上涌有关。NASA 也记录过水汽迹象，可能来自近表层冰升华或冰火山活动，具体过程并未由此确认。谷神星富含水冰且有近期地质活动线索，但没有确认持续地表喷泉。[NASA 谷神星事实页](https://science.nasa.gov/dwarf-planets/ceres/facts/) · [Dawn 对亮斑的解释](https://science.nasa.gov/svs/bright-spots/) · [NASA Dawn 谷神星任务资料](https://science.nasa.gov/mission/dawn/science/ceres/)

尚无谷神星生命证据。水冰、盐类和可能的地下卤水用于讨论过去或局部环境，不等于存在生物。

### IA 资源与生物调查

IA 将水 `minecraft:water` 配置为谷神星 LuV 级流体矿脉，基岩矿物含岩盐与重晶石。现场采样路线使用白斑盐壳、含冰裂隙岩、低压融盐井与结晶回水盘。事件可增加水汽、冰霜读数或盐壳表面变化的情境，但不能直接生成水、盐或基岩矿脉产量。[IA 行星工业与现场采样](../57-planet-industries.md) · [谷神星水矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/luv/ceres_water.json) · [谷神星岩盐矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/luv/ceres_rock_salt.json) · [谷神星重晶石矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/luv/ceres_barite.json)

采样的生物学记录应标注“无已知生命迹象”。可以调查水盐环境、潜在有机物和样品灭菌流程；不能写成谷神星存在原生生物。

### 游戏天气方案

**虚构扩展：** 谷神星冰裂隙附近的冷蒸汽喷口代表间歇性局地逸气，灵感来自水汽迹象以及冰火山可能性。NASA 没有证实此处存在按短周期喷发的危险地表喷口。游戏中喷口位置按事件种子确定，冰裂区域出现概率较高，盐滩较低；轻微预兆后到达短峰值，再逐渐消散。玩家可移出喷口格区或进入有顶掩体，安全露天工作仍可继续。喷发不会改写地形或凭空生成矿物与流体。

## 冥王星 Pluto

### 观测事实

新视野号拍摄到氮冰平原、甲烷霜以及薄而以氮为主的大气。冥王星靠近太阳时表面挥发冰升华，大气扩张；远离太阳时大气可能凝结并以霜雪形式回落。氮冰在当地温度下可缓慢流动，形成冰川地貌。[NASA 冥王星事实页](https://science.nasa.gov/dwarf-planets/pluto/facts/) · [NASA 新视野号氮冰川资料](https://science.nasa.gov/blogs/new-horizons/2015/08/10/atmospheric-escape-and-flowing-n2-ice-glaciers-what-resupplies-plutos-nitrogen/)

### IA 资源与生物调查

现有 IA 配置有冥王星 UV 级氮 `gtceu:nitrogen` 与甲烷 `gtceu:methane` 流体矿脉，以及石英岩、铬铁矿基岩矿脉；工业路线还用到氮霜岩壳、多边冰原、低功耗记录座和封存样品。天气只模拟霜粒附着、局地视距或表面结冰读数，不从空气无成本提取氮气。[IA 行星工业与现场采样](../57-planet-industries.md) · [冥王星氮矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/pluto_nitrogen.json) · [冥王星甲烷矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/pluto_methane.json)

冥王星极冷、稀薄大气和低温液体环境不构成生命发现。没有已确认的地表生命或可供游戏确认为生物样本的观测。

### 游戏天气方案

**虚构扩展：** 事件控制器以稀薄氮大气的凝结与氮霜沉降为背景，做成局部推进的霜雾带。它不是持续风暴，也不把季节性大气变化压缩成真实时间尺度。露天氮霜平原较容易遇到，脊地地形提供局部弱化；地表下方和完整屋顶可避险。强度先轻后重再减弱，允许玩家离开霜带或躲入掩体。事件不冻结区块、不封锁返程，也不清空玩家库存。
