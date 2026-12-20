# 天体模拟与全行星轨道画面

本文记录 2026-12-08 的天体计算与画面设计。首轮离线计算已通过含 GCYR 的开发服验证。客户端接入进度见下节，设备进度见[航天阶段设计](24-space-program-and-industry.md)。

## 后续接入状态

Forge 的基础光图已接入[行星光照](../forge/src/main/java/cn/minerealms/ImmersiveAstra/mixin/client/PlanetLightmapMixin.java)，Oculus 的[光影参数桥](../forge/src/main/java/cn/minerealms/ImmersiveAstra/mixin/client/OculusUniformsMixin.java)另行接入。NeoForge 也有[基础光图接入](../neoforge/src/main/java/cn/minerealms/ImmersiveAstra/space/mixin/PlanetLightmapMixin.java)。跨维亮度和不同光影组合的连续性仍需实机对照。

## 1. 当前实现实际做了什么

下表为图形改造前的基线审计 `e6715de`。该基线的天体服务独立于旧入口运行，光照和飞行物理沿用当时的实现。

| 入口 | 当前事实 | 必须替换/扩展的部分 |
| --- | --- | --- |
| `compat/gcyr/GcyrPlanetProvider` | 读取 6 份 GCYR 行星；配对轨道，非地球仍用地球半径/MU并标估算 | 实际半径、MU、父天体、轨道、自转、气候参数 |
| `client/render/EarthOrbitVisuals` | 只接地球和已有调试 space | BodyId 驱动所有已支持天体，逐维度选择 profile |
| `client/render/AtmosphereRenderer.sunDirection` | 接近轨道时插值到固定方向 `(-.22,.88,.42)` | 按时间/位置算太阳，不把固定向量当物理日照 |
| `client/render/ShaderpackBridge` | 高空把 `rocketWorldTime` 插值到正午，使用单一 Earth 管线 | 同步太阳矢量、光强、半径角、遮挡与母星姿态 |
| `tools/install_rocket_shader.py` | 目前补高度/时钟、尾焰与晚期大气合成 | 材质/光照/阴影/大气全部消费同一坐标变换 |
| GCYR `Planet` | 有 gravity/year/solarPower 等，无精密自转和极轴/半径 | 不能从 `days_in_year` 推导一天，也不能用 solarPower 代替恒星亮度 |
| GCYR `PlanetSkyRenderer` | 多天体常是固定贴图位置/大小，其他随 world time | 保留素材入口，接管天体的物理方位和角大小 |
| GCYR `dimension_type/space.json` | 固定时间 18000，共享 `gcyr:space` effects | 共享类型不代表所有轨道是同一颗星球；按实际维度/观察者处理 |
| Oculus `CelestialUniforms` / `ShadowRenderer` | 各有读取 `getTimeOfDay` 的太阳/阴影路径 | 只加一个 `rocketWorldTime` uniform 不足以纠正 shadow matrix |

当前地球轨道黑空/星点和大气已实测；这不代表其他行星或真实日照已实现。现有 Atlas/LOD 是地球数据，不能直接用于月球、火星、金星。

## 2. 一个可计算的星系，三个坐标层

采用已依赖的 Orekit 12.2.1 和其成熟轨道/坐标工具，补足离线星历与天体旋转资料。首版不写新的 N 体积分器，也不在线查询 NASA 才能进游戏。

| 层 | 单位和用途 | 不承担的职责 |
| --- | --- | --- |
| 天体/轨迹 | 双精度 m、s、kg、rad，惯性系与天体固联系 | 不把数十亿米位置直接传给 float 顶点 |
| MC 世界 | 方块位置、区块、碰撞、真实方块站和玩家 | X/Z 不是全行星绕回的球面经纬，Y8000 不是物理半径 |
| 渲染局部 | camera-relative 浮点，方向、角大小、地平线/大气 LUT | 不反过来决定燃料、日照电力、航行资格 |

`ObserverFrame` 保存 BodyId、参考轨道/发射经纬、局部基向量、真实半径/高度与场景高度映射。一个站内所有人共用站的轨道状态，分离小艇取得自己的状态。地表按注册发射场/落点锚定局部地理切平面，远行时分区重锚并保存，不直接把无限 MC X/Z 绕满地球。

Y8000 是默认飞行场景边界，GCYR 轨道入口当前为 Y600。渲染跨界前后保持同一个观察者物理位置/速度/姿态和宇宙时间；不能因 dimension Y 变成600重新掉回低空浓雾。上升/再入的压力、空气密度用真实高度剖面，不能只看 MC Y。

## 3. 时钟和数据来源

### 3.1 权威时钟

已实现 `UniverseClockSavedData`：持久化时钟 UUID、revision、累计 tick、TT 秒偏移、暂停状态、schema 和定义 hash。当前固定 1×，由成功执行的服务器 tick 推进，停服不推进，卡顿后不追墙钟瞬间补算。后续客户端插值服务器时间，不各自取电脑日期；天体、站轨、日食、发电与航程将逐步接入同一时间。

物理验收先采用 1×，再测明确的时间压缩。正常游玩的日长压缩是可配置游戏规则：若要地球约20分钟一天，倍率约72，必须同步影响轨道、自转、日食与资源时间，不只调太阳贴图速度。不能让推进器燃烧使用1×、同一轨迹却偷偷走72×后还声称物理同步；关键机动使用实际结算时间，安全时间加速需进入明确的 on-rails 模式，并处理多人共享时钟。默认游戏倍率在首次可玩验收后冻结，不在本设计中承诺所有飞行阶段都可快进。

轨道 `dayTime=18000` 不再是太阳权威输入。`/time set night` 不能直接让轨道母星贴图或太阳翼变暗；提供 `/ia op celestial ...` 诊断/测试命令显式调整天体时间。若需要与原版地表时间对齐，单独 `SurfaceTimeBridge` 把同一时钟投影成该地表的昼夜照明值，不每 tick 回写全服 `time set`，不让固定时间元数据否定自转。

### 3.2 星历和参数

太阳系优先使用 Orekit 可读的离线 JPL 二进制星历和 IAU 旋转模型。版本固定、记录 hash/有效日期/参考系/单位，在 CI 和专服加载实测；SPICE `.bsp` 不能未经格式适配就假定可被现有 loader 读取。

JPL 的低精度轨道根数可作初期太阳系视觉数据来源，明确它的日期范围和误差；它的 Earth 项是地月质心，月球需要独立模型，不能把地月间距省掉。生产级数据缺失或超有效期时报告模型状态并使用经过验证的可配置近似，不能静默重新套一份地球常数。

现已打包并实际读取 DE430 的 `lnxp1990.430`，启动核对 SHA-256；有效范围为 1990-01-01 TT（含）至 2070-01-01 TT（不含）。地球与月球分别求位置，GM 与 IAU 天体旋转由 Orekit 12.2.1 提供；TT 时标不依赖在线 UTC/EOP 下载。它使用独立数据上下文，不修改旧导航引擎。文件来源、hash、地球姿态精度与比邻星模型假设见 [数据来源](third-party-celestial-data.md)；天体与时钟的核对方法见[验证入口](#验证入口)。运行内存和客户端帧预算仍待单独采样。

依据：[JPL 行星近似位置](https://ssd.jpl.nasa.gov/planets/approx_pos.html)、[行星物理参数](https://ssd.jpl.nasa.gov/planets/phys_par.html)、[卫星物理参数](https://ssd.jpl.nasa.gov/sats/phys_par/)、[天体动力学常数](https://ssd.jpl.nasa.gov/astro_par.html)。这些分别提供轨道元素、半径/自转、卫星与引力参数；不是完整天气预报模型。

### 3.3 数据契约

| 数据 | 关键字段 |
| --- | --- |
| `CelestialBodySpec` | BodyId、父天体、来源/置信标记、半径、MU、形状、极轴/本初子午线、自转方向/周期 |
| `EphemerisSpec` | 星历提供器/离线资源、参考系、有效 epoch、备选模型；不只存轨道半径 |
| `StarSpec` | 恒星半径、辐射功率、光谱近似、轨迹；双星/多星列表可扩展 |
| `AtmosphereSpec` | 密度/压力高度剖面、Rayleigh/Mie、臭氧/吸收、云层高度、天气类别 |
| `CelestialObservation` | tick/epoch、观察者姿态、太阳方向/距离/角半径/辐照、遮挡率、各可见天体姿态 |
| `PlanetVisualProfile` | 地表/云/大气资源、真实比例、低轨压缩比例、母星图层与着陆视景 |
| `OrbitState` | 中心 BodyId、相对状态矢量或有明确 epoch 的轨道元素、站体 LVLH 姿态和任务归属 |

首批定义来自随 Mod 打包的版本化 `bodies.json`，具有独立 schema 和 hash；尚不支持数据包热重载，也没有新增客户端快照/ACK。后续扩展为 datapack 时，不改名丢弃 BodyDefinition 的旧 NBT；新增数据独立 schema，目录 hash/客户端 ACK 一并升级。旧任务保持已批准的物理版本直至安全结束，下一次任务才采用新参数。

## 4. 光照必须怎么计算

给出首版数学契约；具体求解和坐标变换用 Orekit 等现有库：

```text
sunOffset = starPosition(t) - observerPosition(t)
sunDirectionLocal = inertialToObserver(t) * normalize(sunOffset)
sunAngularRadius = asin(starRadius / length(sunOffset))
irradiance = luminosity / (4 * pi * distance^2)
arrayPower = area * efficiency * irradiance * max(0, normal dot sunDirection) * visibleStarFraction
bodyAngularRadius = asin(bodyRadius / distanceToBodyCenter)
```

星体方向用它相对观察者的状态，不把太阳固定在屏幕角落。`visibleStarFraction` 来自母星/月球对恒星盘的遮挡，半影连续，卫星/站进入夜侧才失去直射。多恒星各自求和，首版阴影选择最强直射源；不能让月亮永远是太阳的反向100单位镜像。

太阳翼局部遮挡采用有预算的稀疏射线/受光区域缓存，方块/姿态变化标脏；面积、朝向和日食是独立因素。GT 发电直接使用服务器同一日照结果，不能信客户端 uniform 或用固定 orbit solarPower 发全天电。

母星明暗是 `surfaceNormal dot starDirection` 与大气/反照率的结果。历史 bug 是误用轨道维度夜晚把整颗地球乘黑；新的真实夜面来自计算出的终止线，和维度固定夜晚分离。地球可给极弱地照/夜光方便观看，但不能让夜面像白天或把地照当成发电用恒星功率。

无大气不等于没有阴影。真实宇宙中仍有直射、遮挡和地照；要修的是错方向的月光阴影、自阴影撕裂、假环境雾与错误 AO，不是全局关掉所有阴影。星点在明亮地表曝光下应减弱，默认提供克制可见度，黑空底色不被假体积云洗灰。

## 5. GCYR 六组轨道与特殊世界

现有 PlanetData 是地球、月球、火星、金星、水星、比邻星 b；黑洞轨道是额外维度，不是第七个普通行星。只对实际注册的维度提供路线，不因为天空画了木星就虚构可落地木星世界。

| 轨道绑定 | 母星与天象 | 本轮视觉目标 | 物理/环境特别规则 |
| --- | --- | --- | --- |
| `gcyr:overworld_orbit` | 地球、太阳、月球 | ISS 级大地平线、薄蓝边、克制云层与黑空；不启用同步轨道模式 | 地球自转与站绕行分别参与观察；真实太阳照亮终止线 |
| `gcyr:luna_orbit` | 月球、地球、太阳 | 灰色无大气地平线，无蓝边/原版云；地球位置与月球姿态一致 | 月球同步自转；无大气动力着陆；地球不恒定固定在所有轨道视角 |
| `gcyr:mars_orbit` | 火星、太阳、火卫一/二 | 红褐地表与很薄大气边；天空整体仍黑，卫星不靠固定 JSON 角度 | 薄大气/尘埃影响地表，轨道本地无沙尘天气 |
| `gcyr:venus_orbit` | 金星云顶与太阳 | 浅色厚云覆盖母星，轨道外部真空黑空；不把地面浓雾铺满轨道 | 逆行慢自转；轨道看云顶，落入大气后才逐渐被厚云遮蔽 |
| `gcyr:mercury_orbit` | 水星、太阳 | 暗灰裸岩母星、较大太阳、硬直射，无遮天蓝雾 | 3:2 自转公转共振；太阳日不能直接用自转周期替代 |
| `gcyr:proxima_centauri_b_orbit` | 比邻星 b、宿主红矮星 | 与太阳系分离的恒星/色温/角尺度；母星贴图有独立 profile | 已知轨道与未知自转/大气分开；GCYR 氧气/宜居设置是游戏设定，不是观测结论 |
| `gcyr:black_hole_orbit` | 特殊场景 | 保留专用黑洞表现，禁止误接 Earth shader；独立描述后扩展 | 不套普通行星的日照/落地/天气。近洞相对论与吸积盘不在首批假装完成 |

依据 JPL 参数，水星自转约58.6天、金星约243天逆行，不能给所有地表相同24,000 tick太阳日。[JPL 行星参数](https://ssd.jpl.nasa.gov/planets/phys_par.html) 支持这些差异。比邻星 b 的约11.2天公转可作为输入；自转、半径和大气未知部分要标为项目假设，不把 GCYR 的地球重力复制成“真实测量”。[NASA 资料](https://science.nasa.gov/svs/orbital-differences-between-earth-and-proxima-centauri-b/)

GCYR 当前 `proxima_centauri_b.json` 的半长轴字段约0.0485 AU可供审计，但 `days_in_year` 整数和 `solar_power` 游戏值不足以定宿主恒星。六组都需要明确参数文件、资源和逐项验证；不能只改一个共享 `gcyr:space` 配置便宣布全覆盖。

## 6. 天气、季节与环境

星历决定日照、昼夜、季节驱动和受热条件；无法单凭行星位置生成真实天气。首版采用各天体可配置的简化天气模型，输出确定性状态并保存，之后再逐渐增加复杂度。

地球保留生物群系天气与已有世界规则，新增太阳/季节输入时不擅自改地形。火星支持尘埃覆盖/风暴模型，金星支持云层/散射和高压环境；它们不会直接复用原版雨雪。无大气天体和所有普通轨道关闭本地降雨/雷暴/地面雾；画面中行星云层属于下方母星材质，不是玩家头顶的云。

轨道热控用日照与遮挡结合辐射模型，不能把维度温度单一常数当成舰体所有表面温度；生命保障首版仍可用平均温度/容量，不做每块墙热传导。太阳风/耀斑属于后期独立随机事件，不由“原版雷雨”冒充。

## 7. 原版与 Oculus/RocketFlow 两条渲染路径

### 7.1 原版路径

将 Earth 专用入口改成 `CelestialVisualService` 与各维度 profile，天空、太阳/月球盘、星点、大气、母星采用同一观察者数据。按实际 ClientLevel 维度选 profile，不全局替换所有共享 dimension effects，也不影响未选择接管的世界。

原版 LightTexture、地表天光/明暗和实体光照需要独立接入；只画一个旋转的太阳不能改变地面朝向光。优先采用有界的环境/日照调制，保持火把等方块光，防止轨道黑空把舱内屏幕/照明一起清零。原版方向性能力与光影不同，不承诺两条路径产生相同的物理阴影质量。

### 7.2 RocketFlow 路径

现有 `rocketWorldTime` 只改部分包内时间，Oculus 的 `CelestialUniforms` 及 `ShadowRenderer` 还会读原世界时间。需要逐目标 manifest 和 runtime profile 控制，统一以下内容：

1. 世界/视图空间太阳矢量、角半径、直射辐照、恒星颜色和可见比例。
2. 天空太阳、行星 BRDF、云层照明、体积散射使用相同方向；单次曝光/色调映射，避免大气被重复提亮。
3. 阴影视图/投影矩阵、阴影源选择与实体/方块光源向量；不能只替换 `sunPosition` 而漏掉 ShadowRenderer 的另一路角度。
4. 真空关闭天气云影、体积空气、洞穴雾和以 MC Y 猜测的低空雾；保留真实太阳遮挡、自阴影和舱内方块光。
5. 切维度时保留相同观察者姿态和恒星方向；渲染历史按视角可重投影时延续，大幅变化则主动清理，不保留旧星球阴影/曝光拖影。

新增 uniform 的名称可用 `astraStarDirection/AngularRadius/Irradiance`、`astraBodyRotation`、`astraOcclusion`、`astraAtmosphereProfile`，但先核实实际 uniform API 和坐标约定；不得把惯性系方向直接作为 view-space `sunPosition`。

RocketFlow 已安装版本为首个适配目标。其他光影可提供可选桥和说明能力，未适配包不宣称太阳和阴影已完整正确；保留原版回退，不能为了适配一个包把所有 Oculus 维度都强制伪装成 Earth。

### 7.3 阴影撕裂专项

现有“近处黑块、远处正常”的症状至少要分别检查：法线/切线与 normal matrix、模型缩放、共面重复面、shadow bias 的距离/斜率、阴影级联、AO/SSAO、法线贴图和模型材质标记。不能看见黑色就一律归为 Z-fighting。

固定镜头，在原版、RocketFlow 关阴影、开阴影、关 normal map 四组对照；捕获材质/法线/深度调试输出，确认哪个 pass 改坏。真空日侧/夜侧分别测。喷流采用自发光但有深度遮挡的独立 pass，不受表面阴影乘到0；大气边缘消烟不消发动机羽流。

## 8. 地表与轨道底图

每个天体的 profile 指定自己的地形来源、图像和云层，严禁共用地球 Atlas 当所有行星表面。优先已有后端素材与低分辨率真实区块采样；缺远处实测数据时标记“未采样”，以该天体生成器/seed 的离线低细节采样补全，不用随机糖果色贴图冒充真实地形。

采样工作以后台队列/磁盘缓存分批执行，服务器主 tick 不为看地球同步生成大面积区块。采样范围、LOD层、世界seed/生成器版本/材质映射进入cache key。实际玩家建造区优先覆盖生成代理；未知区不会被错误标为已扫描资源点。

近轨依旧是大地平线和轻曲率；母星视觉模型随观察者高度和真实半径计算。之前用户要求不启用同步轨道模式仍成立，不到高空就强制切一颗完整小球。行星际远离/抵近时允许母星在视场中缩小/放大，属于航程视景，不是低轨玩法切同步轨道。

## 9. 固定方块的飞行画面

站体和舱内玩家保持静止 MC 局部坐标；客户端从 `StationTrajectory` / `MissionPlan` 获取观察者的惯性位置和姿态。发动机喷流、背景行星角直径、星空方向、太阳位置、屏幕读数随阶段变化，不能用整屏地球贴图直线平移伪装转移。

物理轨迹与视觉压缩映射显式区分：物理距离计算日照、角直径与任务预算，视觉航程可按时间压缩。超过视角精度的远景用方向与角大小，避免浮点抖动；近处船/站仍正常深度渲染。平面上离港是所选 MC 局部观察框架的表现，不代表所有真实机动都只在全球固定 XY 平面。

完整站体在最终交接时才进入目标 GCYR 维度，真实方块/GT迁移规则见24号。画面连续不替代服务器提交与 ACK；失败时显示保持/恢复状态，不先放目标景物假装任务完成。

## 10. 测试和性能门禁

### 10.1 无客户端先测

- 固定 epoch 和观测点，对照星历基准的太阳方向/距离、角大小、旋转与日食；容差随模型来源记录，不用动画截图当数值证据。
- 地表正午/午夜、不同经纬、极区、火星太阳日、金星逆行、水星共振、月球同步自转；Proxima 的假设标记必须同步。
- `/time set` 改轨道 dayTime 后同一宇宙时刻的太阳和发电不变；修改天体时钟后两者同时改变。
- 太阳翼背阳/遮挡/日食输出接近0，亮侧随距离平方和朝向变化；无资源负数、查询时扣水、免费冷却或缓存过期永久发电。
- 独立服务器可加载全部计算类，不引用 Minecraft 客户端/GL；保存重进一致，坏参数、缺星历或越界日期有诊断。
- 每 Body/共享观察轨道采样一次，按快照插值；不每台机器、每个玩家、每帧重复求星历。约1 Hz日照快照起步，遮挡或快速机动提高本地更新率；具体预算通过采样确定。

### 10.2 客户端必测

六个普通轨道 × 原版/RocketFlow × 至少日照/遮挡两状态，另测黑洞不被 Earth profile 污染。每组仰视、地平线、俯视、近看船/站、舱内、FOV变化、重进和资源重载。至少一次地球/一次月球的真实升空与下降，验证场景交接前后太阳/地平线和阴影连续。

ISS 风格的亮暗循环不能一刀切“每半圈一定有夜晚”，某些轨道/季节可持续受光。NASA 的轨道与照明资料明确涉及轨道倾角、季节和太阳 beta角，作为日食用例来源：[ISS 轨道教程](https://eol.jsc.nasa.gov/Tools/orbitTutorial.htm)、[照明技术简报](https://www.nasa.gov/wp-content/uploads/2023/03/artemis-lighting-considerations-overview-technical-brief-ochmo.pdf)。

服务端数值通过后才进入这些画面检查；客户端截图和 GPU 性能单独记录，不能把专服冒烟结果写成“Shader 已验证”。

## 11. 实施次序

1. C0a：已完成离线 loader/数据、单位/参考系/epoch/来源/有效期和六个 Body/宿主 Star 描述。
2. C0b：已完成服务器 `UniverseClock`、星历/旋转/观测/日照及数值断言，含 GCYR 的专服保存重启验证通过。
3. C0c：六组 GCYR 维度已有地表/轨道参考观察者采样和纯日照功率接口。待接实际飞船/站观察者、客户端版本化快照、天气模型及太阳翼机器；旧任务参数暂不切换。
4. C1a：原版各维度天空/环境与观察者桥，先恢复正确方向和黑空，再细化散射。
5. C1b：RocketFlow 与 Oculus 阴影/主光源同源接管；逐 pass 排查近处撕裂，补真空喷流。
6. C1c：与新原型箭、S 站、站间航程接入；再做每个天体的地表采样/云层和天气细节。

这条次序把“先有真实计算，再画符合计算的天空”作为门禁；模型和贴图可以并行准备，但不能继续扩大只对地球固定正午有效的渲染分支。

## 验证入口

2026-12-08 的首轮 `verifyCelestial` 包含 243 项断言，覆盖六天体、距离、方向、角尺度、日食、日期边界、星历哈希与时钟存取。该数字只对应当时的样本。运行新版时应保留测试输出，并分别记录客户端的光照表现。服务端第一次启动及重启时间不能当作帧时间。

诊断命令见[指令手册](commands.md)。`/ia op celestial status` 查看世界时钟，`/ia op celestial observe immersiveastra:earth` 核对观测值。调整时钟使用相对 J2000 TT 的 SI 秒，改动前先记录原值。
