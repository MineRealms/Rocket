# Rocket × TaCZ 兼容与联动可行性报告

2026-12-19 · Immersive Astra（IA，沉浸式火箭）× Timeless and Classics Guns Zero · 工程评估

> 本文保留当时两个分支的调研和测试。现有可选兼容入口见 [TaczIntegration](../common/src/main/java/cn/minerealms/ImmersiveAstra/compat/tacz/TaczIntegration.java)。弧光 AMR、弹种切换和太空适配的使用方法见[玩家手册](wiki/tacz.md)。原方案中的独立附属和配方建议不代表当前安装要求。

**建议先做 Forge 1.20.1 的可选联动。** 两版 IA 与 TaCZ 1.1.8 都能在受测专服启动，实际货运端口可以完整转移两种弹药和一把带余弹的枪。首版最值得做的是让空间站**按口径叫货**，并解决持枪乘坐火箭时的操作冲突。上游已有识别 TaCZ 子弹的通用治安代码，可直接复用。暂不承诺客户端、整条跨维航线或 NeoForge 已兼容。

最容易误判的场景：空间站有 23 发 5.56、缺 9mm。当前调度若按 `tacz:ammo` 检查库存，会把这 23 发算进 9mm 的库存；若改填 `tacz:9mm`，它又不是注册物品。**物品能送到，调度仍可能送错或不发货。** 客户端实测前，整合包可先给每种口径独立的收发仓，只允许外部按完整物品数据分流后入仓，避免混仓触发补货。

## 阅读范围与版本

| 对象 | 本次基线 | 可以据此判断什么 |
| --- | --- | --- |
| 当前项目 `ROCKET` | `main@228deaf0`，12 月 13 日；Forge 成品 SHA-256 前缀 `14cdc5f1f965` | 首要对象。当前航天、EVA、航线和装甲车；未包含下行新增的枪声判定模板 |
| 同仓工作树 `ROCKET-upstream-main` | `ca64cc79`，12 月 18 日，与本地缓存的 `origin/main` 一致；成品 `c8aebb2e731f` | 额外评估主世界城邦、火星交易所、架设武器、载具和独立格雷武库。非当前分支现状 |
| `TACZ` | Forge 1.20.1，源码 `9fda291e`；测试成品 `tacz-1.20.1-1.1.8.jar`，`a466b1de1f7a` | 使用本地现成 JAR。工作树另有未提交的构建、枪匠台界面、材料解析与配方改动；不据此推定发行包也有这些行为 |
| `TACZ-1.21.1-reference` | `0c186754`，1.2.0-hotfix；NeoForge 21.1.233 编译基线，声明 [21,) | 与 IA 的 1.21.1 / NeoForge ≥21.1.262 / Java 21 声明有交集；只检查源码，未运行 |

评估当日的本地分支相对当时缓存的远端跟踪分支独有 1 个提交、缺 53 个。两份 IA 的文件名都为 `immersiveastra-1.0.0.jar`，测试时按哈希隔离，未合并分支。提交号标识阅读的源码，哈希标识实际运行的二进制；未做逐字节可复现构建。未从公开发布页确认更新版本，结论仅覆盖表中样本。

## 专服实测与对照

Minecraft 1.20.1、Forge 47.4.29、Temurin 17.0.18，独立本机测试目录，使用新平坦世界。TaCZ 源码编译基线为 Forge 47.3.19，其 JAR 声明允许本次版本。按服务端出现 `Done`、实际命令回读、测试输出和正常落盘判断；两次失败运行也返回了 0，故不能只看退出码。

| 组合 | 观察结果 | 边界 |
| --- | --- | --- |
| 当前 IA + GTCEu 7.5.3，分别不装和安装 TaCZ | 两组都能启动；有 TaCZ 组关服重开后，原版箱内两种弹量、GunId、余弹和膛内状态逐字一致 | 验证普通容器存档，不等于货运在途存档 |
| 当前 IA + GT + TaCZ + AE2 / GuideME | 端口实际转移共 40 发，源端清零，接收端保存再读取仍为 17、23 和 AK 余弹 7 | 探针调用真实端口方法；未让 ME 网络或真实发射台发货 |
| 上游 IA + 上述组合 + Astra Civilization + Astra Thief | 同样保留两个弹种和枪械状态；IA、文明两份枪声识别器分别返回 `true,false` | 同一模拟玩家同一刻的两颗独立子弹；未跑真人开枪、警卫追捕和解除通缉 |
| 上游再加 GCYR 0.2.9 快照、ModularUI、Registrate | 单一 LDLib 1.0.40.b、Configuration 3.1.0 下成功启动，启用 16 个数据包；在 `gcyr:mars` 查询时间返回 1，货运、识别结果复现 | 命令证明维度可解析，未验证火星建筑自然生成、舱压和飞行 |
| 上游扩展组合，GT 高阶开关对照 | 关闭时 `gcyr:passes_flood_fill` 缺 UEV、UIV、UXV、OpV 供氧器引用；开启后启动日志中该报错消失 | 是配置相关的观测，不能由此推断气密正确，也不建议为消日志擅改整包进度 |

**两个容易错归给 TaCZ 的问题：**

- 无 AE2 时，两组都有 `immersiveastra:blocks/freight_me_bridge` 战利品表引用未注册物品的报错；装 AE2 和 GuideME 的组未再出现。IA 的 `FreightBlocks.java:45` 按 AE2 是否加载决定注册，`FreightAe2.java:57–65` 才创建方块与物品。建议将对应掉落表也按条件加载，并单测无 AE2 启动。
- 初次扩展测试漏放独立 Configuration，GT 内嵌 2.2.0 被选中，GCYR 在 `GCYRConfig.init:18` 报 `NoSuchFieldError: YAML`；去掉 TaCZ 和探针仍复现。原失败组补入 3.1.0 后启动，再用单一 LDLib 重建精简组也通过。版本要求见 [开发环境说明](38-development-runtime-bundle.md)。首次平坦世界还出现过一次缺少 layers 的生成器报错，之后显式提供地层。联网版本检查超时未阻断本次启动。

## 联动优先级与实现边界

### 1. 轨道补给：先把订单写准确

**实测。** 用 TaCZ 的 `AmmoItemBuilder`、`GunItemBuilder` 创建物品，调用 IA 的 `FreightPort.select → fit → take → receive → save → read`。本次将源端、目标端构造在测试服内存中，比较目标端保存前后的完整标签，得到：

```text
IA_TEST filter=tacz:ammo matches=true,true total=40 tacz:9mm.registered=false narrow=0
IA_TEST sourceAmmo=0 targetAmmo=40 saveEquals=true slots=tacz:9mm*17,tacz:556x45*23,tacz:ak47@7
```

当前 [FreightFilter](../forge/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightFilter.java) 第 39–43 行只看注册名或标签；上游第 46–54 行额外支持舱芯序列号，仍未检查弹种。TaCZ 的 `ModItems.java:19–34` 把普通枪、散弹药物品、弹药箱分别注册；不同口径共享 `tacz:ammo`，默认包在受测 JAR 内有 24 个弹药索引、54 个枪械索引。附加枪包会改变集合。

**建议设计。** 首版增加显式的 `ammo:tacz:9mm` 与 `gun:tacz:ak47` 选择器（建议语法，当前不能填写），旧 `tacz:ammo` 保持“任意散装弹药”的含义。按 `IAmmo.getAmmoId`、`IGun.getGunId` 匹配，用 `TimelessAPI.getCommonAmmoIndex/getCommonGunIndex` 检查服务端枪包。枪包缺失时暂停对应订单，显示缺失 ID；禁止降级到宽泛筛选。弹药箱另走 `IAmmoBox`，第一期不把箱数计作发数，也不自动拆箱。

同一个选择器要贯穿选材弹窗、JEI 拖入、网络校验、航线持久化、目标库存、在途统计、AE2 供货和最终提取。当前 `FreightData.java:762,809–824,853` 用筛选控制调度，`FreightAe2.java:103–126` 同样调用匹配；`FreightPort.java:137–145,184–214` 用完整标签扣货、序列化。**按口径选货，按原栈交付**；不要用枪 ID 重新构造在途物品，否则可能重置配件、涂装和余弹。

**可玩的第一条链路。** 地面 GT 生产 9mm → LP-2 / C-20 运到 S-0 → 站内低于 16 发时补到 64 发 → 再由探险队领用。例：有 10 发 9mm、40 发 5.56、12 发 9mm 在途，应再申请 42 发 9mm。阈值为建议值，具体装运容量由 IA 限制。航线规则见 [自动货运](42-freight-dispatch.md) 和 [货物托管](47-automation-cargo-custody.md)。

### 2. 乘员与驾驶：先解决输入，再谈车载枪

**源码确认默认键重叠；尚未用客户端复现双触发。**

| 输入 | IA Forge | TaCZ | 建议 |
| --- | --- | --- | --- |
| R | 火箭面板、部分舱内控制 | 换弹 | 分配不同按键，按座位决定哪个操作有效 |
| G | 长按执行离舱流程 | 切换射击模式 | 离舱保留独立长按与反馈，切火不能推进离舱计时 |
| Z | 向左滚转 | 配件改装界面 | 飞控时禁止弹出改装页 |
| H、鼠标左右键 | 上游装甲车攀爬、载具射击和交互 | 检视、开火、瞄准 | 驾驶或操作武器时由载具独占，普通乘客按服务器策略处理 |

依据：`RocketClient.java:30–33,46–75,129–135`，上游 `ArmoredVehicleControls.java:16–32,75`，TaCZ 的 `ReloadKey / FireSelectKey / RefitKey / InspectKey / ClientPreventGunClick`。另测 EVA 手臂、瞄准镜、滚转相机、准星与换维后恢复。IA 的 `EvaSuitLayer.arm` 与 TaCZ 的 `FirstPersonRenderEvent` 处理不同的渲染事件，不能仅凭两者都能取消事件断定冲突。

服务器用 `GunShootEvent` 检查扣扳机权限，用 `GunFireEvent` 复核每次击发，客户端同步抑制动画与输入。TaCZ `LivingEntityShoot.java:134–156` 的部分闭膛路径在前一个事件前已移弹入膛；`ModernKineticGunScriptAPI.java:151–193` 在常规击发事件后扣弹、生成弹体。禁止开火要验证弹匣加膛内总数、连发中途换座和上下车恢复，不能只取消鼠标事件。

### 3. 城邦与火星：复用既有治安，另做 NPC 持枪

**仅上游 Forge 已测到识别能力。** `forge/gradle/shared/NpcGunfire.java.template:38–57,81–87` 接收新加入、玩家持有的投射物，能按路径识别 `tacz:bullet`，按玩家、维度、刻与起点去重。测试为 FakePlayer 设置两颗真实 TaCZ 弹体的所有者，直接调用两份 `discharge(EntityJoinLevelEvent)`。两边均为第一颗有结果、第二颗无结果。未把事件投到全局总线，未验证玩家是否真正获得通缉效果。

上游 `VillageRules.java:215–233` 还要检查主世界与保护区；`ExchangeLaw.java:116–128` 按射手起点找交易所。先测区内朝天、区外射入、同刻霰弹、跨刻点射和消音武器。不要追加一套无条件的开火通缉监听；“区内开枪”和“区外伤人”应分开计责。TaCZ 的 `EntityKineticBullet.java:577–589` 会按普通与穿甲比例两次调用 hurt，不能把每次伤害回调都当成独立枪击。

**NPC 主动用枪仍需开发。** 上游 `HandEntity` 多处依赖 `BowItem / ArrowItem`，直接塞枪不足以使其射击。建议只试一类守卫、一把枪和一种弹，复用 `IGunOperator.fromLivingEntity` 的 draw、aim、shoot、reload 与返回状态；补上视线、友军遮挡、背包扣弹、缺弹退回旧 AI、死亡掉落和第三人称姿势。先验证少量 NPC，再测多人聚集下的服务端刻耗时。

### 4. 气密、弹道和装甲：分别验证

- **气密与设施保护，优先级高。** 受测新服 `config/tacz-common.toml` 中 `DestroyGlass`、`ExplosiveAmmoDestroysBlock`、`IgniteBlock`、`IgniteEntity` 均为 true；是否生效还取决于弹种、方块和环境。TaCZ 的 `DestroyGlassBlock.java:19–30` 可直接破坏符合条件的玻璃。普通弹孔粒子不等于舱壁破口。公共站先用保守配置测试，再评估按区域限制；`AmmoHitBlockEvent` 单独无法覆盖实体命中和延时爆炸。用 IA 的 `StationPressure.habitable/leaks` 检查普通玻璃、专用舷窗、舱门、管线和修补后的真实舱压。
- **低重力弹道，中高工作量。** 当前 IA 在月面给相关对象使用 1/6 重力，注入点包括 `AbstractArrow` 和 `ThrowableProjectile`。TaCZ 的 `EntityKineticBullet` 直接继承 `Projectile`，自行扣除 gravity 和 friction（第 187–188、272–285 行），也会同步初始参数。不能假设自动获得月球或轨道效果。首版保留默认弹道；后续先对照主世界、月面、轨道无重力区和人工重力舱，用相同枪弹、方向与飞行刻数比较落差，再决定是否在发射时调整参数。不要再加一套逐刻重力。
- **装甲与载具，中高工作量。** IA 装甲车是可命中的非生物实体。TaCZ 命中前事件允许检查目标，但后续受伤和击杀专用事件针对生物，不能用它们覆盖全部车辆。先记录车体、乘员、EVA 套装的实际损伤，再决定减伤或耐久规则。上游 `MountedGun.consumeRound` 与 `AirWeapons.shoot` 已有自己的消耗和命中路径；接入 TaCZ 时每次射击只允许一个系统扣弹、一个系统算伤害。

### 5. GT 制造与格雷武库：共享进度，保留物品身份

建议用可选配方先接一条散装弹药产线。用默认枪包 `data/tacz/recipes/ammo/9mm.json` 的 10 铜锭、2 火药、50 发作为成本对照；若只是新增 GT 批量路线，枪匠台仍可生产，不能宣称已强制电压解锁。要限制进度还需统一战利品、交易、枪包自带配方与工作台入口。GT 配方加载时点可能早于枪包索引，需用重载和冷启动分别验证。

上游 `armory/README.md` 定义了独立的 `mrarmory`，有 GT 电力、特定目标和研究规则。建议保留原装备与旧 ID，让 TaCZ 承担实弹武器，武库继续承担电力和特殊装备；不要把武库全部替换为 TaCZ 枪。此次运行组合未包含武库。发布时按 TaCZ 仓库的代码和素材许可分别审核，优先引用玩家已有枪包，不随桥接包复制默认模型、声音和贴图。

## 交付顺序与放行标准

**推荐结构：** IA 内提供通用的可扩展货物匹配接口，独立兼容附属依赖 IA 与 TaCZ，GT、AE2、文明、GCYR 分别按实际存在启用。没有附属时维持原版航线行为；已有扩展筛选的订单在附属缺失时应暂停并保留原字符串。测试探针用反射访问包内类仅用于验证，正式实现不要依赖反射改私有库存。NeoForge 单独接事件总线与物品读写：参考版的 `AmmoItemDataAccessor.java:26–42` 使用 CUSTOM_DATA 与 MAX_STACK_SIZE，不能照搬 Forge NBT。两端可共享筛选语义和测试用例。

| 阶段 | 首个可交付结果 | 达标条件 |
| --- | --- | --- |
| P0 共存 | 一套固定依赖、独立键位与座位规则 | 双客户端进同一专服，地面、火箭、EVA、驾驶位逐项测试；无重复开火、误离舱、镜头残留或换维掉线；缺 TaCZ 时 IA 仍可独立启动 |
| P1 补给 | 9mm 精准订单和一条 GT 批量配方 | 混仓只取指定口径；普通总线、ME 供货、LP-2 → S-0 实跑，满仓、在途重启、撤权和枪包缺失均不丢货、不复制、不串弹 |
| P2 治安与安全 | 复用上游枪声判定、站区保护 | 真人在边界内外测试，霰弹不重复报警；保护区无越权破坏，允许破坏时泄漏、隔舱、维修可观测 |
| P3 扩展 | 守卫持枪、载具适配、低重力弹道各做独立原型 | 逐项证明消耗守恒、归责正确、双端一致；NeoForge 用自己的依赖矩阵重新验收 |

如仅面向当前分支，优先交付 P0、P1；需要完整城邦或火星治安时，先确定采用上游哪一版。**最小可发布范围是“稳定共存 + 一条准确补给航线”**，当前证据支持投入开发，尚不足以直接宣布该范围已经通过验收。

[测试记录、JAR 哈希、原始输出摘录与探针源码](validation/tacz-20261219/evidence.txt) · [项目玩法与依赖](../README.md) · [自动化货物托管](47-automation-cargo-custody.md)
