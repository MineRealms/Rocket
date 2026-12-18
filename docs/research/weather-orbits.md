# 木星高轨与土星环天气和危险

本页记录观测依据、IA 既有作业资源和游戏化风险区域。方块坐标、预警时间与强度是玩法抽象，不映射真实轨道半径或辐射剂量。

## 木星高轨：带电粒子暴露

### 观测事实

木星有强烈的带电粒子辐射带。NASA 的 Europa Clipper 辐射研究资料把木星粒子辐射场与地球辐射带作数量级比较；Juno 则用专门的屏蔽舱保护敏感电子设备，并通过轨道设计限制最强辐射区内的时间。真实强度会随位置、粒子种类和设备屏蔽变化，不能用一个全轨道常数代表。[NASA Europa Clipper 辐射监测研究](https://science.nasa.gov/mission/europa-clipper/spacecraft-instruments-radiation-monitoring-study/) · [Juno 辐射防护舱](https://www.missionjuno.swri.edu/spacecraft/juno-spacecraft/radiation)

### IA 资源与生态调查

IA 的木星高轨环境是开放作业区，不登记生物群落。ZPM 级独立流体矿脉提供氢、氦或氪；氪必须单独勘探。高轨采气和氦三级航线构成工业用途，辐射天气不增加气脉产量，也不直接损毁矿点。[IA 行星工业与现场采样](../57-planet-industries.md) · [木星轨道氢](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/jupiter_orbit_hydrogen.json) · [木星轨道氦](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/jupiter_orbit_helium.json) · [木星轨道氪](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/jupiter_orbit_krypton.json)

### 游戏天气方案

木星高轨在 Y=123 的已有主台、避风舱与返航路线保持可用。游戏把高轨地图中心作为安全驻留区，在其外侧设置两段有限宽度的辐射走廊；它们是为地形坐标设计的空间，不是精确磁场图。走廊中的风险随坐标和事件种子分块变化，有安全缝隙，并在事件内经历轻微、增强、峰值和消退阶段。玩家可以返回中心、横向离开粒子带、升降离开高度窗，或进入密封舱与屏蔽掩体。短时粒子噪声读数不扣除资源、不造成永久设备损坏。未屏蔽露天区才受影响。

## 土星环：冰粒密集段

### 观测事实

卡西尼观测表明，土星主环以水冰颗粒为主，颗粒从细尘到巨石大小不等；稀薄 E 环的大量物质来自土卫二羽流。任务设计会避开环平面中较密集、较大的粒子区域，因为撞击会危及航天器。[NASA 卡西尼环系综述](https://science.nasa.gov/mission/cassini/science/rings/) · [NASA 卡西尼常见问题：环粒范围](https://science.nasa.gov/mission/cassini/faq/)

### IA 资源与生态调查

土星环没有 IA 注册生物群系。现有 UV 级水流体矿脉和磁铁矿基岩脉用于洁净冰粒与采样加工路线；这些资源来自既有矿脉或回收设备，天气不凭空生成水或磁铁矿。[IA 土星环水矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/uv/saturn_rings_water.json) · [IA 土星环磁铁矿](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/uv/saturn_rings_magnetite.json) · [IA 行星工业与现场采样](../57-planet-industries.md)

### 游戏天气方案

土星环的原始 Y=123 着陆台、长栈桥与返航位置保持安全。程序化冰碎片的三条生成弧（圆心 `(0, -512)`，径向约 553–566、581–603、626–647 格）形成有限的危险带；实现沿这些现有曲线取稍宽的走廊，并在稀疏区保留间隙。风险只在碎片高度附近出现，强度按坐标和事件种子移动，在峰值前后保留离开的时间。玩家可离开弧带、沿径向进入空档，或升降数格避开碎片层。密封舱与屏蔽面由上层暴露判定保护；环影与碎屑天气不制造持续冲击、地形改写或可重复免费采冰。

两处轨道作业区均没有可采样的原生生命记录。遥测、粒子和冰屑样品作为非生命环境观测处理，不代表存在生物。
