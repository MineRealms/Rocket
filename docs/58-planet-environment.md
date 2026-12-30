# 从日照到采气，再到外星工厂

[星历与环境接口](#查询星历和环境) · [群系和地形](research/58-biomes.md) · [生物与地牢](research/58-encounters.md) · [冶金配方](research/58-metallurgy.md) · [装备图册](#远征装备的美术与玩法) · [附属接管](research/58-replacements.md)

## 现在能做什么

飞到土卫六，别把琥珀色天空当成光伏阵列的读数。太阳在当地看起来很小，大气外辐照度约为地球的百分之一，厚雾让抵达地面的直射光更少。可以把家里的反应堆供电方案带过去，也可以保留太阳能板给小型设备缓慢充电。

用 UV 气体收集器，电路 25 收氮，22 收甲烷。想大量供应甲烷，仍然值得勘探地下矿脉。采气量取决于大气压强和体积分数，基岩矿脉按储量和区块结算。土卫六的雾、井下的烃类资源和外面的太阳是三个不同的问题。

### 两版 GT 气体收集器

每批 600 tick。数字为电路号和单批 mB，按当前环境表自动生成。机器只在表中指定的维度满足这九条配方。GT 默认空气配方和[原有基岩采气](41-space-mining.md)继续保留。

| 地点 | 最低档位 | 可选产物 |
|---|---|---|
| 火星 | IV | 17 二氧化碳 3063，18 氮 86，19 氩 51，20 氧 4，21 一氧化碳 2 |
| 金星 | LuV | 23 二氧化碳 3860，24 氮 140 |
| 土卫六 | UV | 25 氮 3800，22 甲烷 200 |

使用 512,000 mB 名义进气量，按 101,325 Pa 折算，单批总等效体积上限 4,000 mB。各气体按原始份额向下取整。缺少注册项时跳过对应气体，不把丢失的份额平摊给别的气体。低于 100 Pa、真空和压力未知的地点没有这类采气。木星高轨是作业平台，取气仍需找独立矿脉。

主世界的完整昼夜为 10 分钟。其他地表按平均太阳日的比例推进各自的时钟，金星睡眠只推进金星的时间。比邻星 b 保持潮汐锁定，轨道作业区的光照仍由其轨道决定。

### 查询星历和环境

管理员在所在维度执行 `/ia op celestial environment`。同一服务器时刻的多地点对比可用下面的 Java 接口。地球轨道的移动空间站继续按站点自身轨道求值。地面板按固定参考子午线取样，避免把相隔几百格的玩家误算成在行星两端。

| 接口 | 返回值和单位 |
|---|---|
| [PlanetEnvironment.profiles()](../common/src/main/java/cn/minerealms/ImmersiveAstra/core/celestial/PlanetEnvironment.java) | 维度 ID 到不可变环境档案的映射。含地球和 16 个远征地点。未登记的维度查询单条返回 null。 |
| [CelestialService.environment](../forge/src/main/java/cn/minerealms/ImmersiveAstra/platform/forge/CelestialService.java) / [NeoForge](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/platform/neo/CelestialService.java) | 服务端每秒更新一次的 Sample。初始化前、停服后和未建模维度可能为空。 |
| `PlanetEnvironment.sample(engine,id,tt,latitude,longitude)` | J2000 起算的 TT 秒，纬度和经度用弧度。光向为东、上、南。外部模型按参考球中心和局部地平线近似。 |
| `a.relativeTo(b)` | 从 b 指向 a 的三维向量，单位米。要求同恒星且同一时刻，拒绝把互不相关的恒星局部坐标相减。 |
| `light().irradiance()` / `surfaceWattsPerSquareMetre()` | 前者为未遮挡的大气外直射辐照度，后者已计入地平线、食、面板朝向和大气透过率。 |
| `watts(normal,area,efficiency,visibility)` | 局部法向、面积 m²、效率和局地可见比例。结果为 W。屋顶、遮挡等由调用者提供。 |
| `profile().spinHours()` / `solarDayHours()` | 有符号恒星自转周期和平均太阳日，以小时计。负号表示逆行，潮汐锁定假设下太阳日可为无穷大。轨道平台取参考运动周期。 |
| `fieldNanoTesla()` / `pressurePa()` | 大致赤道内禀偶极场 nT 和参考压强 Pa。-1 表示未知。0 不排除局部磁异常、感应场或稀薄外逸层。 |
| [PlanetAtmospheres.ambient](../forge/src/main/java/cn/minerealms/ImmersiveAstra/environment/PlanetAtmospheres.java) / [NeoForge](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/environment/PlanetAtmospheres.java) | 解析当前注册表中的实际流体。气体成分不自动赋予呼吸、温控或耐压能力。 |

[环境表](../forge/src/main/resources/data/immersiveastra/celestial/environments.json)随模组打包，启动时读取。保留已有 [DE430 数据和校验值](third-party-celestial-data.md)与存档时钟。未知星球不会默认为地球。

### 发电、传感器与画面

1. 真实能量用恒星光度除以球面面积，再乘面板面积、入射余弦、效率、可见份额和透过率。地球轨道 1 AU 处约为 1361 W/m²。49 m²、20% 的 IA 地面阵列上限 480 EU/t。按游戏约定 1 J 折合 1 EU，零头留到后续结算，满仓拒收的整数电量不会累积。
2. 远征地点的原版阳光探测器按水平辐照度对数映射至 0–15，再计入天空光通道。暗室保持零，反相模式输出 15 减去正相值。主世界探测器按原版规则读取主世界时间。
3. 画面以每地的天色、雾色、光谱色、暗部下限和曝光参数驱动[共享着色器](../forge/src/main/resources/assets/immersiveastra/shaders/include/planet_sky.glsl)。晴天水星会压缩亮部，冥王星保留低照度轮廓，最小太阳半径约 1.4 像素。视觉增亮绝不回流到发电和红石。不开光影时仅调整天空光占优势的部分。RocketFlow 走相同星历输入，雾设置中可切换行星效果。
4. 月面沿用已有地球模型。木卫、土卫天空按母星方向、视半径和遮挡画出云带或环。土星环倾角是视觉近似。两条渲染路径共用算法，单独调参，无需维护十六份彼此分叉的着色器。

### 精度和数据来源

- 原有地球、月球、火星、水星、金星使用 Orekit 和 DE430。木星、土星、冥王星取 DE430 对应系统参考位置。巨行星卫星使用平均轨道半径、参考相位和近似共面圆轨道，适合游戏中的相对视角与遮光，不能用于预报真实食时。参考 [JPL 行星物理常数](https://ssd.jpl.nasa.gov/planets/phys_par.html)、[JPL 卫星平均轨道根数](https://ssd.jpl.nasa.gov/sats/elem/) 和 [NASA 太阳辐照度](https://data.giss.nasa.gov/modelforce/solar.irradiance/)。
- [谷神星](https://science.nasa.gov/dwarf-planets/ceres/facts/)取平均公转距离，主带和两处轨道取游戏参考位置。比邻星 b 延用原假设轨道。巴纳德 C 是本模组设定，恒星光度、距离与自转均为设计值。大气透过率、外逸层成分和部分微量气压仅用于游戏近似，磁场为参考标量，尚无动态磁层模拟。
- 大气参考 [NASA 火星和金星组成表](https://ntrs.nasa.gov/api/citations/20220019141/downloads/NASA-TP-20220019141.pdf#page=72) 和 [NASA 土卫六资料](https://science.nasa.gov/saturn/moons/titan/facts/)。磁场参考 [NASA 行星磁学](https://ntrs.nasa.gov/api/citations/20150011017/downloads/20150011017.pdf?attachment=true#page=47) 与 [木卫三磁矩研究](https://ntrs.nasa.gov/citations/20020044825)。

## 冶金与探索设计稿

本节起的冶金、装备和地貌均为设计稿。独立 GLB 模型仅供预览。现有采样与加工见[行星工业](57-planet-industries.md)，已接入群系和聚落见[行星文明与生态路线图](42-planetary-frontier.md)。

![四台机器](../art/planetary58/machines/machine_concepts.png)

推荐先做火星与金星的耐蚀泵衬支线。旧采样设备直接供应材料，玩家可以从循环验收台读出成品的服役批数。进入木星系后，热障衬板和梯度换热面板才开始竞争同一个设备选配位。完整的六种材料和 28 条拟议配方见[冶金表](research/58-metallurgy.md)。[机器建模脚本](../art/planetary58/machines/build_machines.py)可重新生成四个独立模型。

## 远征装备的美术与玩法

![月弧星盘、日冕圆盾、裂隙风铃、墨潮典册](../art/planetary58/relics/relics.png)

左上至右下为四件原创幻想装备。外轮廓在关闭发光效果时仍可辨认。第一人称缩小悬浮装饰的运动幅度，物品栏和远景优先使用静态小图。可查看[生成脚本](../art/planetary58/relics/build_relics.py)和[网格规模](../art/planetary58/relics/manifest.json)。

| 模型 | 玩法定位 | 动效与限制 |
|---|---|---|
| [月弧星盘](../art/planetary58/relics/lunar_astrolabe.glb) | 月球幻术法器。辨认镜室中的虚像，恢复遗址壁画缺失的星位。 | 外弧逐格点亮，内弧反转，实体镜座仍需完成校准。 |
| [日冕圆盾](../art/planetary58/relics/solar_aegis.glb) | 水星防护装备。记录一次昼夜交替，把环境热冲击转成短时缓冲。 | 八瓣依次变色，停留在阴影里不能无限补充。保留舱外服和耐热门槛。 |
| [裂隙风铃](../art/planetary58/relics/rift_chimes.glb) | 木卫二共鸣法器。遗迹中的回声会让隐藏的冰层裂缝显形，队友可同步看到。 | 五根音管独立摆动，用不同刻纹提供无声提示。不会在基地里破坏方块。 |
| [墨潮典册](../art/planetary58/relics/ink_codex.glb) | 巴纳德 C 邪术法器。收录观测所中的影像残片，让不同队员读到互补线索。 | 翻页时水晶短暂脱离书脊。记录归队伍共享，重复调查不重复发放稀有材料。 |

配套的工业装备建议占用随身工具位，保留现有胸甲槽的气密和温控校验。以下为额外拟议配方，每批一件。

| 装备 | 机器与耗时 | 投入 | 用途 |
|---|---|---|---|
| 断层光谱仪 | IV 组装机，400 tick | 镜面偏振校尺、双孔滤管 ×2、IV 传感器、钨钢板 ×4 | 指示附近已加载区块的岩层变化，不读取未生成矿脉。 |
| 耐蚀取样背架 | LuV 装配线，600 tick | 耐蚀泵衬、抗冻密封条 ×2、LuV 泵、承压壳体层压板 ×4 | 分仓存放两类现场样品，封存前检查样本地点。 |
| 磁偏观测臂带 | ZPM 装配线，800 tick | 低噪声接收片、导热底板、ZPM 传感器 ×2 | 给出参考磁场和当地异常标记。未知值显示“无数据”。 |
| 深冷回收箱 | UV 装配线，1,200 tick | 难熔导向块、绝热样袋 ×4、柔性冷封圈 ×2、UV 电路 ×2 | 标识货箱内的温度敏感委托，装载仍遵守既有载荷和权限。 |

### 地貌、遭遇和解锁顺序

每个地表规划 4–6 种群系，13 个地表共 57 个。主带、木星高轨和土星环走三维作业分区。先用火星盐井验证新旧区块衔接，再做金星双誓渠地炉、木卫二冰下压闸站和巴纳德 C 墨潮观测所。首次进入可用通用器材，新装备提供更快的复查和探索捷径，禁止形成“奖励是进门的唯一前置”的循环。

设计沿用了 [GTOCore 的探测任务分段](https://github.com/GregTech-Odyssey/GTOCore-Main/blob/730228cefa3a3f614e7abbe951456e3b7798a363/src/main/java/com/gtocore/data/quest/chapter/BeyondTheStarsChapter.java#L113-L177)、[Galacticraft 火星的多类图纸](https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/mars/MarsModule.java)和 [ExtraPlanets 的环境防护思路](https://www.curseforge.com/minecraft/mc-mods/extraplanets)。具体群系和遗址入口见[地貌表](research/58-biomes.md)与[遭遇表](research/58-encounters.md)。
