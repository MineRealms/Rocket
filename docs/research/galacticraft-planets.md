# Galacticraft 与附属的星球玩法调研

调研范围为 Minecraft Forge 1.12.2 的 Galacticraft Legacy 4.0.7、ExtraPlanets 0.8.0、Galaxy Space 2.2.0。内容来自发布页、对应版本源码、资源索引和 Wiki，未启动客户端。表中“资源登记”表示核实到本地化名称或静态资源，具体矿脉分布、掉率和运行时效果仍需在对应版本实测。IA 对照范围为现有地球轨道母站、短驳航线、主带、行星遗址和 GTCEu 工业链。 [Galacticraft Legacy 发布页][gc-release] · [ExtraPlanets 发布页][ep-release] · [Galaxy Space 发布页][gs-release] · [IA 行星远征](../53-planet-expeditions.md) · [IA 太空采矿](../41-space-mining.md)

## Galacticraft Legacy 4.0.7

| 目的地 | 到访与进度 | 代表物品和方块 |
| --- | --- | --- |
| 主世界 | NASA 工作台组装 T1 火箭。发射前准备燃料、氧气装备和降落伞。可先上月球或建地球空间站。 | 发射台、燃料装载机、炼油机、硅晶圆、电路制造机、压缩机、氧气面罩、供氧装备和分容量氧气罐。 [本体资源说明][gc-core-lang] · [供氧教程][gc-oxygen] |
| 地球轨道空间站 · T1 | 天体图创建独立维度，起点是一间小舱和着陆平台。玩家扩建舱体、密封供氧、设置气闸和访问权限。 | 锡装饰方块、氧气收集机、供氧机、氧气密封机、气闸、旋转推进器。Wiki 内建站材料清单有旧版标注，本文未把它当作 4.0.7 配方。 [空间站说明][gc-station] · [本体资源说明][gc-core-lang] |
| 月球 · T1 | 无可呼吸空气，低重力。陨石坑和月村提供探索点。月球地牢由进化骷髅首领掉钥匙，宝箱机制可给 T2 火箭图纸或月球车图纸。4.0.7 村民源码另有两种图纸互换条目。 | 月表覆土、月尘、月岩、铜锡矿、奶酪矿、月球蓝宝石矿、陨铁、月球地牢砖、月球车、T1 钥匙。 [月球][gc-moon] · [月球地牢][gc-moon-dungeon] · [T1 奖励注册][gc-core] · [村民交易源码][gc-villager] |
| 火星 · T2 | 红褐色陨坑、山脊和峡谷。地下地牢由进化苦力怕首领守钥匙，T2 奖池登记三种图纸，分别为 T3 载人火箭、货运火箭和 Astro Miner。月球取得 T2 图纸之后才来火星取 Desh。火星还有可孵化的 Slimeling 和可携带库存的背包。 | 火星风化层、火星岩、Desh 矿与块、铜锡铁矿、地牢砖、Slimeling 蛋与背包、冷冻休眠舱、地形改造机、发射控制器。 [火星][gc-mars] · [火星模块][gc-mars-code] · [T2 图纸种类][gc-mars-schematics] · [行星资源说明][gc-planets-lang] |
| 小行星带 · T3 | 低重力漂浮岩体，用抓钩跨越岩体，采钛铁矿作钛料。Astro Miner 从专用停靠座出发执行采矿，路径与停靠也成为工程问题。 | 小行星岩、暗色饰块、铝矿、铁矿、钛铁矿、钛块、抓钩、Astro Miner、2×2×2 采矿机停靠座。 [天体登记][gc-asteroids] · [小行星矿物生成][gc-asteroid-gen] · [采矿机实体][gc-astro-miner] · [行星资源说明][gc-planets-lang] |
| 金星 · T3 | 硫酸与喷气口构成地表危险。可寻找坠毁探测器，或把地热机放在合适的硫蒸汽喷口上获得波动电力。T3 地牢首领是 Spider Queen，奖池含火山镐和金星材料。 | 软岩、硬岩、火山岩、浮石、焦岩、方铅矿、太阳矿、金星地牢砖、硫酸、喷口、地热发电机、坠毁探测器、太阳阵列控制器和模块。 [金星模块及进度][gc-venus] · [金星方块][gc-venus-blocks] · [地热机逻辑][gc-geothermal] · [探测器战利品][gc-probe] |

小行星带和金星在同一火箭阶级分别提供立体机动采矿与地面环境工程。水电解机提供氢和氧，甲烷合成机消耗氢与碳源，液化机把甲烷做成可用燃料。在玩法上，基地选址、储罐回填和返程备料都能依赖生产线。 [行星资源说明][gc-planets-lang] · [T3 小行星登记][gc-asteroids] · [T3 金星登记][gc-venus]

## ExtraPlanets 0.8.0

该版本要求 Galacticraft 4 build 255 起及 MJRLegendsLib。表中的数字是静态到访阶数和宝箱阶数，所有地牢奖励均以本地化的击败首领开箱描述为准。配置把水星至阋神星相关地牢、火箭和装备串联，高阶图纸的具体掉率未验证。 [发布页][ep-release] · [构建版本][ep-build] · [行星登记][ep-planets] · [配置][ep-config] · [资源与宝箱说明][ep-lang]

| 目的地 | 到访 / 宝箱 | 代表资源与场景 |
| --- | --- | --- |
| 水星 | 3 / 4 | 水星岩与地牢砖、汞矿、碳矿、感染水。 [资源说明][ep-lang] · [地牢战利品表][ep-mercury-loot] |
| 谷神星 | 4 / 未在该表登记 | 铀矿、谷神星岩砖、放射性水、结晶盐水。可做同一航级上的流体与危险资源支线。 [行星登记][ep-planets] · [资源说明][ep-lang] |
| 木星 | 4 / 5 | 钯、镍、红宝石类矿物（Red Gem）、地牢砖、液态岩浆。附属采用游戏化可到访地形。 [行星登记][ep-planets] · [资源说明][ep-lang] · [地牢战利品表][ep-jupiter-loot] |
| 土星 | 5 / 6 | 镁矿、黏液矿、感染石、地牢砖、液态烃、液态甲烷以及液态萤石。 [行星登记][ep-planets] · [资源说明][ep-lang] |
| 天王星 | 6 / 7 | 水晶矿、白色宝石矿、地牢砖与冻结水。本地化列有对应桶装资源。 [行星登记][ep-planets] · [资源说明][ep-lang] |
| 海王星 | 7 / 8 | 锌矿、蓝宝石类矿物（Blue Gem）、地牢砖、液氮与放射性水。 [行星登记][ep-planets] · [资源说明][ep-lang] |
| 冥王星 | 8 / 9 | 钨矿、冥王星岩砖和地牢砖。更新记录提到天体图冥王星图标参考 NASA 图像。 [行星登记][ep-planets] · [资源说明][ep-lang] · [更新日志][ep-changelog] |
| 阋神星 | 9 / 10 | 暗铁矿、阋神星岩砖与地牢砖。 [行星登记][ep-planets] · [资源说明][ep-lang] |
| 开普勒 22b | 10 / 未在该表登记 | 致密煤、铂、五色钻石矿，液态焦糖与巧克力。登记为可呼吸环境，形成终点资源支线。 [行星登记][ep-planets] · [资源说明][ep-lang] |
| 卫星支线 | 不按主线宝箱表 | 火卫一、火卫二，木卫一至四，土卫五、六、八，天卫三、四及海卫一。可从资源说明确认木卫一液态岩浆，木卫二放射性水和结晶盐水、木卫四结晶盐水、土卫六液态甲烷、海卫一氮冰。其他卫星独有矿脉和活动未逐项核实。 [发布页天体清单][ep-release] · [流体说明][ep-lang] |

环境由压力与辐射系统管理。不同阶宇航服、喷气背负部件、重力靴与便携太阳能模块提供装备分工，去污机处理辐射，增密机压密流体。源码还有破碎机、蒸发室、晶化器、净化器和化学注射机的 JEI 配方分类。Haumea、Makemake、柯伊伯带及部分系外天体在发布页明确标作星图展示项。 [配置][ep-config] · [资源说明][ep-lang] · [JEI 目录][ep-jei] · [发布页][ep-release]

## Galaxy Space 2.2.0

发布页列 AsmodeusCore 与 MixinBooter 为依赖。下面的阶数依据 2.2.0 的 `SolarSystemBodies#setProviderData`，维度注册受配置与母天体状态影响。源码注册给若干巨行星保留星图及卫星入口，其中木星地表提供器注释掉了，另有独立木星轨道站分支。该分支沿用金星的到访阶数。 [发布页][gs-release] · [版本文件][gs-version] · [天体和维度登记][gs-bodies]

| 目的地 | 到访 | 代表资源与玩法 |
| --- | --- | --- |
| 火卫一 | 2 | 风化层、铁、陨铁、镍、Desh，适合同一航级的近行星外采。 [天体登记][gs-bodies] · [资源说明][gs-lang] |
| 水星 | 3 | 独立表层、次表层与岩石，铁、镍、镁矿。其矿品与 ExtraPlanets 的汞矿、碳矿不同。 [天体登记][gs-bodies] · [资源说明][gs-lang] |
| 谷神星 | 3 | 表层岩、白云石、陨铁及独立地牢砖、顶板、地板，源码有谷神星宝藏房。地牢具体掉表未独立核实。 [天体登记][gs-bodies] · [谷神星宝藏房][gs-ceres] · [资源说明][gs-lang] |
| 木卫一 | 4 | 火山灰、铜、硫、火山矿、熔岩和硫喷口，以及有专用寻宝房的地牢。 [地牢及维度][gs-io] · [资源说明][gs-lang] |
| 木卫二 | 4 | 表面冰、棕冰、岩石、硅矿、铝矿、绿宝石矿，登记有喷口和水下喷口。当前维度使用 World Engine 版本。 [天体登记][gs-bodies] · [资源说明][gs-lang] |
| 木卫三 / 木卫四 | 4 | 木卫三登记镁矿和钛铁矿，木卫四登记独立表层岩和石材。未核实木卫四的专属结构和战利品。 [天体登记][gs-bodies] · [资源说明][gs-lang] |
| 土卫二 | 5 | 冰层、冰下岩、煤矿与未知晶簇。维度登记允许在两种世界生成器间切换。 [天体登记][gs-bodies] · [资源说明][gs-lang] |
| 土卫六 | 5 | 地形生成引用液态乙烷—甲烷方块，大气登记含氮。表岩、次表层与岩石之外，资源登记列有蓝宝石、绿宝石、煤、钻石、青金石及红石。 [土卫六地形][gs-titan] · [天体登记][gs-bodies] · [资源说明][gs-lang] |
| 天卫五 / 海卫一 | 5 / 6 | 各有可配置地表维度，更新日志明确提到海卫一喷口修复。专属产出未对照生成表。 [天体登记][gs-bodies] · [更新日志][gs-changelog] |
| 冥王星 / 柯伊伯带 / 妊神星 | 6 | 三者有实际维度提供器与传送类型，冥王星大气登记含氮。与 ExtraPlanets 的柯伊伯带展示规则不同。 [天体登记][gs-bodies] |
| 巴纳德 C1 | 2.2.0 新增 | 有雪表层、冰下岩、冰滴石生成，资源模型还列铁、铜、锡及缟玛瑙矿。其他系外天体的发布页状态和实际工作量未逐项验证。 [更新日志][gs-changelog] · [维度生成][gs-barnard] · [模型目录][gs-barnard-models] |

可调节重力模块、太阳辐射磁场发生器、轻重宇航服、抗辐射药、地质扫描器、电动可改装采气器、水培底座及堆叠种植模块，是可抽出为基地设备的玩法。T4–T6 火箭、许可证、耐用箭体/头锥/尾翼和离子引擎提供了模块化方向。代码有高级火箭装配开关，资源中标为 WIP 的等离子与黑洞发动机保留为资料，不计作已完成进度。 [资源与游戏内手册文本][gs-lang] · [天体和图纸登记][gs-bodies] · [更新日志][gs-changelog]

## 贴图目录与授权证据

| 来源 | 可复查的样本 | 授权判断 |
| --- | --- | --- |
| Galacticraft | 月球铜矿、天体图月球/火星/金星图标、金星软岩至浮石四种岩面、硫酸流动与静止纹理、火星与金星地牢宝箱。资源分散在 `galacticraftcore/textures` 和 `galacticraftplanets/textures`。 [Core 纹理目录][gc-core-textures] · [Planets 纹理目录][gc-planet-textures] | TeamGalacticraft 的 4.0.7 发布版根文件和发布页标 MIT。micdoodle8 原仓许可则明确把纹理、模型、声音纳入其“源代码”定义，并有专门的使用条款。两者是不同发布链证据，本文未确定每项继承素材的权利链。 [4.0.7 MIT 文件][gc-license] · [原仓许可][gc-old-license] |
| ExtraPlanets | `mercury_surface.png` / `mercury_sub_surface.png` / `mercury_ore_carbon.png`，`ceres_ore_uranium.png`，`jupiter_dungeon_brick.png`，`pluto_ore_tungsten.png`。可复查表层、次表层、矿、砖、资源储块的同素材族。 [方块纹理目录][ep-textures] | CurseForge 标 Custom License，作者许可允许整合包使用，并对代码修改、代码与资产提取设有限制。公开仓库或天体图声称参考 NASA 不能单独说明衍生像素素材可移植。 [发布页][ep-release] · [作者许可说明][ep-permissions] · [完整许可证入口][ep-license] |
| Galaxy Space | `blocks/solarsystem/europa/europa_brown_ice.png` / `europa_surface_ice_2.png`、`io/io_ash.png`、`enceladus/enceladus_crystal.png`、`titan/titan_grunt.png`，以及磁场发生器与 T4–T6 许可证图标。 [纹理目录][gs-textures] | CurseForge 标 All Rights Reserved，作者允许整合包及自定义资源包，并明确禁止擅取代码或资产。自定义资源包可提供替代材质，原资产没有因此获得再发布许可。 [作者发布页与许可][gs-release] |

IA 可从目录观察同一星球的自然岩面、矿石覆盖、工业饰面和独立危险流体如何区分。沿用 IA 自产的 32×32 世界方块纹理规格，按矿物结构和设备状态重绘。地表材料先定义原岩、风化层、加工砖和开采痕迹，机器另定义运行、缺料和停机的可读状态。天体图、设备、物品、模型和界面保持原创表达。本文仅索引参考文件，未复制或导入外部贴图。 [IA 行星材料](../40-planetary-materials.md) · [IA 现有地球纹理来源记录](../texture-credits.md)

## 与 IA 现有玩法衔接

| 优先级 | 原创玩法 | 首个可验收的闭环 |
| --- | --- | --- |
| 高 | **金星喷口作业**。金星遗址和采矿已涉及硫系材料与酸性流体。为金星井区设计在地硫蒸汽检测和选择管路的任务，用当地硫酸与热端供能做设备耗材。 | 扫描两处喷口估计流量和腐蚀，携带适配接头接入井台，连续运行一批得到硫系原料或可送站的校准件。把接续快的着陆点与输出高的危险喷口设计成实际选择。 [IA 金星井](../venus-wells.md) · [IA 太空采矿](../41-space-mining.md) |
| 高 | **主带采样信标与回收**。IA 已有机动背包、废弃中继、勘探记录与密封矿匣，沿原线路增加可放置的样本信标和回收装置的停靠任务。 | 以一份矿芯钻样登记一处岩体，在舱侧验证耐冲击和推力数据后建立运输标签。矿匣随现有货权和派单路线进厂，批量回收的前提是已保留至少一条手工落地取样路线。 [IA 主带与勘探](../53-planet-expeditions.md) · [IA 货运](../42-freight-dispatch.md) |
| 高 | **遗址校准与可替代解锁**。既有月球镜阵与火星城可分别出具光学校准、泵站承压工艺记录。玩家可选在地勘探取得首件，或用多个取样报告在工厂合成等效校准件。 | 限定一个工艺件实际改进正在使用的设备，例如给返程舱增加抗尘接口或给采矿舱滤膜增加总使用批次。项目先验收遗址记录、配方与运输，避免单一随机掉落成为停滞点。 [IA 月球镜阵](../lunar-resonance.md) · [IA 火星城](../mars-city-redvault.md) · [IA 行星材料](../40-planetary-materials.md) |
| 中 | **水星过夜路线**。利用现有水星 LuV 氙远征和汞系原料，引入可预测的太阳照射、阴影藏身点与短时充电补给。 | 航图仪标出两段日照和一个遮蔽点，辐射或热负载沿选路变化。移动采样提供首件，固定遮蔽站提供更长维护窗。 [IA 水星边境](../mercury-frontier.md) · [IA 航线](../53-planet-expeditions.md) |
| 后续 | **巨行星轨道及卫星目标**。先把可调用的着陆维度和轨道目标做实。可用木卫二冰下采样或土卫六甲烷分离来区分卫星；现有 IA 航图尚不提供木星至海王星地表。 | 每个新增天体先交付一个航线前提、一种环境决策、一台可回送产物的设备和一条往返路径。已有水星及金星依赖氙、比邻星 b 依赖氦三，新增线路可先验证运输价值。 [IA 远征目标](../53-planet-expeditions.md) · [IA 行星用材与维度](../40-planetary-materials.md) |

以上优先级是调研中的设计建议。第一轮适合挑选一条环境作业和一条返站加工闭环验证，无需改变现有电压阶梯。运行时仍待验证原模组的个别地牢掉率、矿脉分布、附属共装配置及具体资产权利链。 [ExtraPlanets 与 Galaxy Space 共装说明][ep-compat]

[gc-release]: https://www.curseforge.com/minecraft/mc-mods/galacticraft-legacy
[gc-license]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/LICENSE
[gc-old-license]: https://github.com/micdoodle8/Galacticraft/blob/master/LICENSE.txt
[gc-moon]: https://galacticraft.mods.wiki/wiki/Moon
[gc-moon-dungeon]: https://galacticraft.mods.wiki/wiki/Moon_Dungeon
[gc-oxygen]: https://galacticraft.mods.wiki/wiki/Tutorials/Oxygen
[gc-station]: https://galacticraft.mods.wiki/wiki/Overworld_Space_Station
[gc-mars]: https://galacticraft.mods.wiki/wiki/Mars
[gc-core]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/core/GalacticraftCore.java
[gc-core-lang]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/resources/assets/galacticraftcore/lang/en_us.lang
[gc-planets-lang]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/resources/assets/galacticraftplanets/lang/en_us.lang
[gc-villager]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/core/entities/EntityAlienVillager.java
[gc-mars-code]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/mars/MarsModule.java
[gc-asteroids]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/asteroids/AsteroidsModule.java
[gc-asteroid-gen]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/asteroids/world/gen/ChunkProviderAsteroids.java
[gc-astro-miner]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/asteroids/entities/EntityAstroMiner.java
[gc-venus]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/venus/VenusModule.java
[gc-venus-blocks]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/venus/VenusBlocks.java
[gc-geothermal]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/venus/tile/TileEntityGeothermalGenerator.java
[gc-probe]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/resources/assets/galacticraftcore/loot_tables/crashed_probe.json
[gc-core-textures]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/tree/4.0.7/src/main/resources/assets/galacticraftcore/textures
[gc-planet-textures]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/tree/4.0.7/src/main/resources/assets/galacticraftplanets/textures
[ep-release]: https://www.curseforge.com/minecraft/mc-mods/extraplanets
[ep-permissions]: https://docs.mjrlegends.com/Other/permissions/
[ep-license]: https://docs.mjrlegends.com/Other/licence/
[ep-compat]: https://docs.mjrlegends.com/ExtraPlanets/1.12.2compact/
[ep-build]: https://github.com/MJRLegends/ExtraPlanets/blob/fc4a4cb830897da032477210db458a0567948957/build.gradle
[ep-planets]: https://github.com/MJRLegends/ExtraPlanets/blob/fc4a4cb830897da032477210db458a0567948957/src/main/java/com/mjr/extraplanets/planets/ExtraPlanets_Planets.java
[ep-config]: https://github.com/MJRLegends/ExtraPlanets/blob/fc4a4cb830897da032477210db458a0567948957/src/main/java/com/mjr/extraplanets/Config.java
[ep-jei]: https://github.com/MJRLegends/ExtraPlanets/tree/fc4a4cb830897da032477210db458a0567948957/src/main/java/com/mjr/extraplanets/jei
[ep-lang]: https://github.com/MJRLegends/ExtraPlanets/blob/fc4a4cb830897da032477210db458a0567948957/src/main/resources/assets/extraplanets/lang/en_US.lang
[ep-changelog]: https://github.com/MJRLegends/ExtraPlanets/blob/fc4a4cb830897da032477210db458a0567948957/CHANGELOG%20AND%20FUTURE_PLANS.txt
[ep-textures]: https://github.com/MJRLegends/ExtraPlanets/tree/fc4a4cb830897da032477210db458a0567948957/src/main/resources/assets/extraplanets/textures/blocks
[ep-mercury-loot]: https://github.com/MJRLegends/ExtraPlanets/blob/fc4a4cb830897da032477210db458a0567948957/src/main/resources/assets/extraplanets/loot_tables/dungeon_mercury.json
[ep-jupiter-loot]: https://github.com/MJRLegends/ExtraPlanets/blob/fc4a4cb830897da032477210db458a0567948957/src/main/resources/assets/extraplanets/loot_tables/dungeon_jupiter.json
[gs-release]: https://www.curseforge.com/minecraft/mc-mods/galaxy-space-addon-for-galacticraft
[gs-version]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/version.txt
[gs-bodies]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/java/galaxyspace/systems/SolarSystem/SolarSystemBodies.java
[gs-lang]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/resources/assets/galaxyspace/lang/en_US.lang
[gs-changelog]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/changelog.txt
[gs-io]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/java/galaxyspace/systems/SolarSystem/moons/io/dimension/WorldProviderIo.java
[gs-titan]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/java/galaxyspace/systems/SolarSystem/moons/titan/dimension/ChunkProviderTitan.java
[gs-barnard]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/java/galaxyspace/systems/BarnardsSystem/moons/barnarda_c1/dimension/WorldProviderBarnarda_C1_WE.java
[gs-barnard-models]: https://github.com/BlesseNtumble/GalaxySpace/tree/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/resources/assets/galaxyspace/models/block/barnarda
[gs-textures]: https://github.com/BlesseNtumble/GalaxySpace/tree/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/resources/assets/galaxyspace/textures
[gc-mars-schematics]: https://github.com/TeamGalacticraft/Galacticraft-Legacy/blob/4.0.7/src/main/java/micdoodle8/mods/galacticraft/planets/mars/items/ItemSchematicTier2.java
[gs-ceres]: https://github.com/BlesseNtumble/GalaxySpace/blob/edce326c127b15ac387b6c0ba27d9b0e42a22eeb/src/main/java/galaxyspace/systems/SolarSystem/planets/ceres/world/gen/dungeon/RoomTreasureCeres.java
