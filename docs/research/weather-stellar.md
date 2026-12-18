# 地球与比邻星 b 恒星天气调查

本页记录地球 `minecraft:overworld` 的轻微地磁极光和比邻星 b `gcyr:proxima_centauri_b` 的恒星耀斑暴露。恒星活动只属于各自星系；地球极光是视觉现象，比邻星耀斑才进入玩家暴露等级。

## 现实依据与游戏映射

| 地点 | 观测依据 | IA 现有环境、资源与生命 | 现实边界 |
| --- | --- | --- | --- |
| 地球 | 极光来自太阳风粒子经地球磁层导向后与高层大气碰撞。小幅地磁活动也会出现极光，因此有极光不代表地面居民正遭受危险剂量。[NASA 地球观测站：地磁暴与极光](https://science.nasa.gov/earth/earth-observatory/an-awesome-aurora-151254/) · [NASA：太阳风](https://science.nasa.gov/sun/what-is-the-solar-wind/) | 主世界沿用原版陆地、海洋和生物群落，不新增地面采矿资源。IA 的地球轨道空间矿脉有 `gtceu:hydrogen`、`gtceu:helium_3` 流体与镍、钛铁矿基岩矿脉，归属轨道地点，和地表环境分开。[轨道流体矿脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/iv/earth_orbit_hydrogen.json) · [轨道行星工业](../57-planet-industries.md#其他地点怎么搭) | 地球生物圈是现实存在的；本分类器不会改变动植物、气候、采矿或地面设备，只给出弱极光是否可见的等级。世界坐标被当作游戏画面中的极光幕位置，不当作真实地理纬度/经度。
| 比邻星 b | 比邻星是会随机发生亮度剧烈变化的耀斑星。NASA 对 Proxima b 的建模研究指出，高能辐射和频繁耀斑可能削弱其大气；实际大气是否存在、能否保留以及表面条件尚未确定。现有观测没有发现行星生命。[NASA/ESA：比邻星耀斑星](https://science.nasa.gov/asset/hubble/proxima-centauri/) · [NASA：Proxima b 大气存留模型](https://science.nasa.gov/universe/exoplanets/an-earth-like-atmosphere-may-not-survive-proxima-bs-orbit/) | IA 将它设为潮汐锁定的六群系世界。游戏内有氦、氩流体矿脉，铂、硫铂矿与硅酸盐相关资源；自然生态含红光掠虫、苔背兽、冰膜伏兽、夜帷鹿、日冠蜥，并有植物、授粉、食草、捕食和聚落。[群系方案](58-biomes.md) · [生态盘点](../42-planetary-frontier.md#野外生态缺口) · [工业资源](../57-planet-industries.md) | 潮汐锁定、有液态水、保护性磁层和整套地表食物链均是模组世界观或仍待验证的条件。IA 的动植物、聚落和活动耀斑是科幻设定，不是天文学观测结论。

## 事件玩法

等级为 `0` 安全、`1` 轻微、`2` 常规、`3` 峰值。

- **地球弱极光。** 仅露天时评估；种子确定一个轴向/斜向的极光幕，幕带每 768 格重复并以每秒 2 格移动。只在事件的中段输出一级，其余时间为零。等级完全是视觉提示，调用方可据此绘制弱光幕；不影响玩家、无线电、能源、温控或地面天气。
- **比邻星 b 耀斑。** 仅在明面、暮带、暗面三个既有地表群系评估，地下菌床不入候选。种子选择方向和坐标偏移，粒子暴露带每 1,536 格重复并以每秒 10 格移动，距带 72、192、352 格分为峰值、常规、轻微。事件沿八等分先升后降；厚顶棚降一级，地下深度达到 4 格、12 格再各降一级。玩家可在预报与光照/仪表征兆出现后退至岩层或地下避峰。坐标带是未知磁层和地表屏蔽差异的玩法抽象，不能用来预测真实 Proxima b 的磁极足迹。

分级只报告环境读数。遮蔽的实际效果、设备行为和生物反应由调用方决定，不在此分类器中扣减物资、伤害玩家或改写生物。[实现：Stellar.java](../../common/src/main/java/cn/minerealms/ImmersiveAstra/environment/weather/Stellar.java)

## 可复查的 IA 资源条目

- [比邻星 b 氦脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/proxima_centauri_b_helium.json) · [比邻星 b 氩脉](../../forge/src/main/resources/data/immersiveastra/gtceu/fluid_veins/mining/zpm/proxima_centauri_b_argon.json) · [比邻星 b 矿物脉](../../forge/src/main/resources/data/immersiveastra/gtceu/bedrock_ore_veins/mining/zpm/proxima_centauri_b_platinum.json) · [比邻星生物代码](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/fauna/PlanetFauna.java)

GTCEu 的氦、氩、铂和硫铂条目是游戏内工业勘探设定。它们不代表已从 Proxima b 取回地质样品。
