# Pollution 联动与 EV–IV 平价魔法推进

初稿：2026-12-09。以下第 1–12 节保留原设计和当时的验收状态。首批实现与操作见第 13 节。

承接 [24 号航天规划](24-space-program-and-industry.md)、[22 号后端解耦](22-provider-decoupling.md)和 [36 号研究与后勤](36-research-logistics-and-eva-power.md)。本轮不安装运行依赖、不改火箭模型、不启动客户端或服务器。36 号新增功能在 `a7ecaa3` 仅编译通过，其运行验证状态不因这份文档改变。

## 1. 已确定的定位

用户最新约束优先：**神秘、星能火箭是 EV–IV 的便宜平替，不是后期终极推进。**

| 阶段 | 本项目的定位 |
| --- | --- |
| LV | 不开放航天设备或飞行能力 |
| MV | 仅预制材料，不开放魔法火箭 |
| HV | 现有化学路线独立完成 P-01、L-10、C-20、首登与基础站；不添加魔法前置 |
| EV | 开放低成本神秘/星能发动机，用于小载荷、近地轨道、站点服务和地月任务支援 |
| IV | 同两种推进体系的可靠性、复用和小型地月往返改进；仍有质量、航程、点火次数上限 |
| LuV 及以上 | 高阶载具、重载任务、远航和大型站体迁移不接受这两种推进配置；不再追加高级魔法发动机 |

“后期不能用”落实为发动机、载具和任务的服务端兼容规则，不靠把耗油悄悄调高。不能把 IV 魔法芯装到 LuV 舰船上，不能串联多台发动机或反复中转绕过任务上限，也不允许把魔法推进当作大型空间站主驱动。

不凭“玩家做出过 LuV 机器”突然使其旧飞船熄火。已允许的 EV/IV 小任务仍属于原来的低阶用途；在途旧任务保留安全返航与回收，不删除物品、强杀实体或吞掉燃料。禁止的是升级成后期推进能力。

## 2. 本轮核对的本地来源

| 对象 | 实际位置与版本依据 | 本轮结论 |
| --- | --- | --- |
| Immersive Astra | `H:\MinecraftMods\ROCKET`，`a7ecaa3f71799a22ec6b92f771fa1201a6a26e3b` | 当前化学飞行、站点与后勤是接入基础；尚无 Pollution/TC4R/星辉联动代码 |
| Pollution 现代移植 | `H:\MinecraftMods\Pollution-Unofficial-1.20.1`，`e2a6b8b4f04f48adac73a6187eaeee193482146d` | 本次材料、配方与 API 的依据 |
| Pollution 原项目 | `H:\MinecraftMods\Pollution`，旧 1.12.2 工程 | 只供设计参考，不把旧 GTQT 配方当作现代可用内容 |
| Astral Sorcery 现代源码 | `H:\MinecraftMods\AstralSorcery-1.20.1`，`869ce1cdca5fbc0dbd2a4b47b065b0fdcf9987de` | 核对实际液态星能、自然光井和时间/天空行为 |
| TC4R 20772 | Pollution 的 `local-repo/dev/tc4port/thaumcraft-forge/0.1.0-20772/` | 有运行、API 与 sources JAR；本轮直接打开 sources JAR 核对公开接口 |
| TC4R 分发包 | `H:\MinecraftMods\tc4r-72-set\1.20.1-forge-20772\dev\tc` 与同版本 `release` 目录 | 可追溯的本地分发位置，不以同名 `TC4` 目录推断 API 版本 |

Pollution 当前 `gradle.properties` 指定 TC4R `0.1.0-20772`，运行版本下界为 `4.2.3.5-1.20.1-port.0.1.0-20772`，星辉 `1.20.1.0`、GTM `7.5.3`。其 `local-repo/README.md` 仍写 20721，部分材料类注释仍说未接入星辉，均不能覆盖实际注册代码。

本地缓存运行工件 SHA-256：

```text
thaumcraft-forge-0.1.0-20772.jar
70FE635919DA8C06EB6E4A16AD3D8E95DF8DB295FE572DFD9471F28E37F97D83
local/astral/astralsorcery/1.20.1.0/astralsorcery-1.20.1.0.jar
B01D7D7F0FED454A48E585BE499FE283336BF6D0B62353557DEA1A3AD878AFF8
```

哈希仅标识现有缓存文件，不证明星辉缓存 JAR 与上述源码 HEAD 同步。首次装入测试 profile 时必须记录实际运行工件，不凭文件名判定一致。

### 依赖与安装边界

Pollution 自身强制要求 TC4R、Astral Sorcery、GTM、Curios `[5.14.1,6)` 和 TerraBlender `[3.0.1.10,4)`；不能只复制一个 Pollution JAR。当前本地 Pollution `build/libs` 未找到产物，ROCKET 的 `.local-cache/gcyr-client/mods` 也未找到上述魔法/污染依赖；本轮没有安装它们。

Pollution 编译使用 LDLib `1.0.40.b`，ROCKET 编译桥使用 `1.0.52.a`。这是需要核对的二进制兼容差异，不是已复现冲突。后续先在独立 GCYR profile 集齐工件，保持现有试玩存档不动。

对 Immersive Astra 而言这些依赖仍是可选项。缺少相关模组时不注册对应联动配方、不主动加载其类；化学路线不变。Pollution 在自己的 TOML 中强制依赖星辉，不代表 Astra 的核心也要强制依赖星辉。

## 3. 已有材料与燃料，不等于已有飞行能力

以下数量、电压和时间来自现代 Pollution 源码；是否在当前游戏实例成功加载，**未运行验证**。

| 已有内容 | 生产与门槛 | 航天用途决定 |
| --- | --- | --- |
| `pollution:infused_energy` | 对应 TC4R `potentia`；秩序流体 1000 + 火流体 1000 → 2000 mB，搅拌机 200t、30 EU/t | 神秘推进的可消耗原料；不是液态星能、不是免费 Vis |
| 六原始要素流体 | 对应要素粉 1 → 144 mB，提取机 200t、30 EU/t；另有要素交换/熔炼路径 | 提供低阶原料，最终发动机仍必须 EV 制造 |
| `astralsorcery:liquid_starlight` | 星辉注册的真实源流体；自然光井使用星辉配方与催化物 | 星能推进的核心原料，不使用虚构的 `starrymansus` 注册项 |
| `pollution:moonlight_resin` | 银树原木 4 + 液态星能 250 + 水 1000 → 500 mB，化反 400t、HV | 可选密封/稳定材料，先核算整条取得成本 |
| `pollution:optical_grade_aquamarine` | 海蓝宝石 4 + 蒸馏水 1000 + 秩序 144 → 粉 4，化反 300t、HV；筛粉 4 得宝石 3，50% 额外 1 | 基础聚焦器与检测组件，不需要 LuV 高级镜头 |
| `pollution:starlight_pollen` | 星辉荧光花 1 → 粉 2，打粉机 160t、MV | 可选地面光学制造、样品与观测耗材，不直接当推进剂 |
| `pollution:arcane_ink` | 花粉、Salisundus、墨囊、月光树脂和魔法流体，搅拌机 HV | 试验记录、封装和任务组件；不当无限推力材料 |
| `pollution:magic_nitrobenzene` | 甲酸铵 1000 + 乙醇 1000 + 硝基苯 10000 + infused_energy 1152 → 16000 mB；魔导化反 200t、480 EU/t | 已有发电燃料，不直接按发电热值换算实体火箭性能 |
| `pollution:infernal_blaze_propellant` | GT 火箭燃料 1000 + 二甲基肼 1000 + 硝酸 10000 + infused_energy 1152 + 铝粉 8 → 16000 mB；800t、480 EU/t | 可做日后可选兼容输入，不作为便宜路线的必需品 |
| `pollution:dragon_pulse_fuel` | 氢氟酸 1000 + 铅锌溶液 1000 + 二甲基肼 10000 + 龙息 4 + infused_energy 1152 → 16000 mB；800t、7680 EU/t | 不作为初版 IV 平替必需品；名称不代表其使用星辉 |

后三种燃料合成都需要不消耗的焦化催化核心。核心与魔导化反的注魔链还涉及其他催化核心、大型化反、魔法控制组件、Valonite、PTFE 等；空白核心链涉及原始珍珠。**不能因某条配方只写 HV 就断言整个设施便宜或 HV 可达。**

元素合金、电池合金和超导材料先保留为后续选配候选，不仅凭名称给出耐热、减重或能源倍率。首批只接入上表能追溯生产的低阶原料；完整成本审计后再决定替代哪些 GTNN/GTCA 组件，禁止因此抬高原有化学配方门槛。

### 两个会破坏平价路线定位的现成设定

1. `GCYRRocketFuels` 已把焚天、龙脉登记成 80t/160t 的 GCYR 火箭燃料，注释明确定位为后期高效率。这里的 duration 不是 Astra 的比冲，也不是发电 EU。新飞行系统不能照搬该效率；本轮未复核 GCYR 运行 JAR 的实际耗油公式。
2. GTNN 的 Rocket Engine 配方是发电配方，两种燃料均有 EV 2048 EU/t 的登记；Pollution 自己的魔法涡轮又是另一套数值。三者不能互相代替。GTNN 还提供额外合成路线，只修改 Pollution 基础配方封不住全部入口。

实施策略：不改坏 Pollution 的原有发电玩法；先只允许两种自有、有限用途的航天混合液。原有高能燃料即使可获得，也不自动被 Astra 所有发动机接受。适配 GCYR 原生飞船时，在 Astra 已接管的载具/任务边界做同样校验，不仅在面板隐藏选项。

## 4. 两条平替路线

先做两个推进家族，不另起一套巨型飞船科技树：

| 家族 | EV 版本 | IV 改进 | 固有短板 |
| --- | --- | --- | --- |
| 神秘推进 M | 低阶要素流体稳定的乙醇混合液；便宜的消耗原料与可更换符文喷注器 | 更可靠的阀组、同级重复点火、喷注器复用 | 载荷低、有限燃烧时间、封装耗材；不能给重型箭集束升级 |
| 星能推进 A | 液态星能与水制成稳定混合液；基础水晶聚焦器 | 改进光学控制、维护周期和小型地月任务能力 | 燃料产率与储运瓶颈、有限推力；廉价量产后仍受质量和任务限制 |

定位是让已玩神秘/星辉的玩家，用现有生产线降低轻型任务的边际成本；从零修完整魔法体系不一定比现有 HV 化学首航便宜，不能假装有这个成本结论。新配方必须避免强制原始珍珠、龙息、LuV 镜头、星座塔或 UHV 网络。

### 拟议配方与成本目标

下面是**待实现的平衡草案**，不是上游配方、实际产率或物理化学公式：

| 拟议产物 | 草案输入与工艺 | 说明 |
| --- | --- | --- |
| `immersiveastra:thaumic_propellant` | 乙醇 1000 mB + 火 288 mB + 能量 288 mB + 秩序 144 mB → 推进混合液 1000 mB；EV 搅拌工艺 200t、1920 EU/t | 消耗所有输入；浓缩损耗不返还，不能逆拆成更多原料 |
| `immersiveastra:starlight_propellant` | 液态星能 1000 mB + 蒸馏水 1000 mB + 秩序 144 mB → 推进混合液 2000 mB；EV 搅拌工艺 200t、1920 EU/t | 水提供随推进剂一同消耗的反作用质量；不在飞行中凭夜色凭空补充 |
| EV 两种发动机模块 | EV 航电、常规金属/密封、基础聚焦器或原始要素稳定件 | 复用装配机和既有设施，首版不新增强制大型魔法化反 |
| IV 改进模块 | IV 控制与耐久件，沿用同两种主燃料 | 不增设“终极星能燃料”，不连接 LuV 星座工业链 |

先以同样目的地、相同实际交付载荷核算，目标是成熟生产线下单次轻型任务的原料与维护成本约为同任务化学方案的 50%–70%。这只是调参目标，尚无实测成本表；不能靠只比较一桶燃料忽略制备 EU、催化物损耗、运回空舱和发射准备成本。

EV 初版以对应化学载具载荷包络约 50% 为起始调参点，IV 上限先按约 70% 评估；最终绝对 kg 值必须由干质量、储箱、推重比和带返航余量的积分结果确定。不得写成“乘一个倍率就保证入轨”。

两种新混合液按自有单组元魔法推进定义计量，不额外重复扣 LOX；这属于游戏设定，不宣称真实航天原理。化学级仍照常扣真实燃料和液氧；生命保障氧气、站点货舱液氧绝不随发动机变化而免除。

### 范围和淘汰规则

- EV 首批只开放无人低轨、地球母站补给/维修、小样品回收；载人变体须另做无人返回与安全资格，不能装好魔法芯就绕过认证。
- IV 可开放有母站支援的小型地月往返；必须完整带回程燃料和生命保障，不给更远行星任务授权。
- 载荷、总质量、目的地集合、点火次数、累计任务航程与最低返航储备同时检查。给低阶载具塞高阶货物或串联拖船也不能扩展上限。
- 保留化学姿控/应急返回接口，不把不稳定的地面节点、远端区块或星座存在性作为航行中持续供能条件。
- LuV+ 大型载具和跨行星迁移拒绝 `M/A` 家族；高级任务必须使用对应正式推进系统。不会推出魔法 H-40、S-50 或魔法大型站体驱动。

## 5. 星能与神秘 API 的真实边界

自然光井不是简单的“露天且夜间才产出”。当前 `TileWell` 的分布取 `gameTime`，白天仍可能有产率；`canSeeSkyDirectly` 当前仅检查维度 `hasSkyLight()`，并不等价于完整遮挡检测。顶部空气和催化物随机破碎另有逻辑，不能凭肉眼看到星空就推断机器会工作。

Pollution 的 IV 工业光井代理更不同：将原生催化物转成 `notConsumable`，每 200t 产出 `productionMultiplier * 1000 mB`，不附加原生催化物损耗或昼夜/天空条件。海蓝宝石对应名义 450 mB/200t，工艺使用 7680 EU/t。新路线必须在这种可持续产液条件下仍不挤掉后期推进，不能只指望燃料稀缺限制它。

首版直接使用已制好的流体，不改星辉全局时间，也不把所有轨道强制改成“永夜星能无限”。太空充能、星座校准等玩法单独做可配置配方和服务器观测条件；不使用 LuV 的观测阵列或高级数据晶片作为 EV/IV 入门前置。空白星座晶片也不是已经绑定有效星座的数据。

TC4R 20772 sources 中已核对：`VisNetworkApi.drain(..., requestedCentivis, VisAction)` 与 `FluxApi.consumeNearby(...)`。Vis、centivis、源质单位、流体 mB、Flux quanta、EU 和 Pollution 工业污染值分别记录，不能混成一个“魔力值”。Pollution 交换器只枚举六原始要素，不能假设直接把 potentia 罐抽成 infused_energy。

地面制备只消费实际提交的流体/物品，原料已经体现要素消耗；不能在同一批次额外再抽一份 Vis。未来若设计直接 Vis 充能，必须先模拟、再执行并持久化到账，不跨维度远程抽节点、不将本来可再生的物质来源宣称为有限矿产。

## 6. 还能做的玩法

以下全部是待开发内容；按复用价值排序，不同时开工。

| 玩法 | 玩家实际做什么 | 消耗与回报 | 限制 |
| --- | --- | --- | --- |
| 廉价站点服务航班 | 设定无人补给/维修，发射 M/A 轻型货舱，真实对接并回收 | 实际货物、燃料和维护件换取已有站点的服务 | 首版优先；不代替重型施工，不改现有补给货物预算 |
| 原料产地与航天分工 | 在地面制备要素/星能推进剂，装罐运往轨道小仓 | 建成一种便宜的专用物流，而不是通用万能燃料 | 不在每个空间站凭空生成节点或免费星能 |
| 魔法异常样本回收 | 无人舱携带封闭样品罐往返，回地面完成一次性分析 | 密封耗材、运力和分析 EU 换取本路线耐久/维护改进 | 来源、所有者、飞行与已分析状态进现有账本；不重复刷证书 |
| 对比试飞 | 同样载荷分别飞化学、神秘、星能箭，回收推力/热控/姿控遥测 | 有效实飞换取该型号复用资格和诊断信息 | 不是通过重复领奖产出资源的刷币任务 |
| 轨道观测与校准 | 在自己的空间站选择观测目标，按服务器天体/遮挡条件完成仪器观测 | 观测耗材与电力换取对应导航/维护选项 | 后续独立内容；不改全局昼夜，不把着色器截图当研究证据 |
| 发射场排放治理 | 建排焰收集、过滤与废液处理，安排停机清理 | 过滤件/水/EU 减少局部工业污染，回收受限副产物 | 可关闭的环境联动，不把整个低空变成强制棕雾 |
| 回收与翻修 | 把回收发动机送回试车台，检查密封与聚焦器，消耗少量零件再出任务 | 用维修换取低阶复用成本优势 | 有寿命与可修复状态，不在分离碎片销毁时偷偷退整箭材料 |
| 独立隔离舱 | 在站上放置屏蔽样品柜/检测机，避免危险样品进入生活区 | 材料与电力换安全存储和分析准备 | 不更改其他玩家站点；不把日常化学航天强制绑定 Warp |

先实现第一项和试飞/翻修的最小部分。轨道采集器、魔法生物圈、跨维星流网络、星际传送、魔法空间电梯均不属于本轮平替路线。

## 7. 污染联动要分清三件事

1. **工业污染**：Pollution 的 `PollutionData` 按维度和 chunk 存储标量。`PollutionEngine.add/scrub` 是现有入口，不是气体物理模拟。
2. **TC4R Flux**：有独立 API 与 quanta；不能直接把一次工业污染增量当成同数值的 Flux，也不能把清理 Flux 自动当成无限发电/免费回收燃料。
3. **玩家 Warp**：是另一种玩家状态，不能因发射一枚日常火箭就强迫增加永久 Warp。

Pollution 当前 GT 排放 Mixin 钩在 `WorkableMultiblockMachine.afterWorking`，遍历消声仓。Astra 发射事件和自定义飞行计算不会因此天然获得正确排放；以后由兼容适配器显式调用，每个事件只结算一次，避免与制备厂原有消声仓排放重复。

首版只对实际有大气的地面排放区增加工业污染，并按事件/消耗量限流；真空不制造可扩散的“雾”。封闭站内危险样品另用局部容器/房间状态，不把共用轨道维度的 chunk 污染直接作为所有站员的暴露依据。更不能因相同 XZ 不同 Y 的站点共用 chunk 而互相伤害。

Pollution 默认有高污染地形转化、Warp 事件和延时爆炸等机制。它们是该模组自身行为，不是本项目新增功能；在独立 profile 中保留明确配置，不默认替用户全局关闭或修改。Astra 新联动不额外触发这些破坏行为。

## 8. 底层接入方式

现有代码不能只把两个流体 ID 加进白名单就完成：

- `HvGroundMachine.selectedFuel/loadTick` 目前选择纯化学燃料，另扣固定液氧。
- `HvVehicle` 固定储量、密度和质量；`HvFlightComputer` 直接使用一级比冲，并在二级/返回分支写死若干推力与比冲。
- `StationLogistics.prepare` 使用飞船 `fuelId` 准备补给燃料，而补给货物与运载火箭自身燃料不一定相同。
- 现有 `IntegrationProfile` 主要描述 builtin/GCYR 行星后端，不应把“用星能发动机”实现成第三种行星后端。

拟新增一个小的 `core/propulsion` 边界：

| 概念 | 必要字段或责任 |
| --- | --- |
| `PropulsionProfile` | 稳定 ID、schema、配方版本、允许发动机、每级储量/密度、有效比冲、推力、点火/维护预算、需不需要独立氧化剂 |
| `PropulsionPolicy` | 制造档位、最高载具/任务档位、目的地集合、干/湿质量和载荷上限、累计航程、返航余量；全部服务端检查 |
| 可选兼容适配器 | 已安装模组/版本与注册项检查、材料/配方入口、污染结算；无相关模组时不加载外部类 |
| 飞行资源账本 | 实际推进消耗与补给货物分开；装载模拟/执行、任务身份、返航/回收、配置变更后的在途快照 |

每级推进使用同一份资料驱动计算、燃料扣除、UI 与尾焰，不能各有一份互相矛盾的倍率。两种流体绝不直接复制发电热值作比冲。低级任务也要把货物、燃料、舱体干重和返程备份计入质量；36 号尚未计入的货物质量缺口必须先补齐。

冻结每次发射使用的 profile ID、版本与内容摘要；重载只影响新任务，在途任务保留已支付资源和安全返回能力。旧 NBT 缺字段时映射到原有化学配置，不更改 `HvVehicle` 枚举 ordinal、旧注册 ID 或已有飞行记录。

优先公开 API、GT 配方与 Astra 自有发射边界。只有外部原生载具能绕过政策、且没有合适 API 时，才增加局部、版本受控的 Mixin；不 Fork Pollution，也不把无关机器大面积改成航天设施。

## 9. Blender 变体与客户端

本轮只列资产合同，没有修改 `.blend` 或输出新渲染图。沿用 [32 号模型合同](32-hv-modeling-handoff.md)。

| 资产 | 复用 | 新做内容 |
| --- | --- | --- |
| L-10-M / L-10-A | `art/spacecraft/light/l10_light.blend` 的箭体、级间、整流罩与 LP-1 | 两套可替换发动机组件；神秘为短喷管、阀块、稳定环；星能为聚焦晶体、导光环和封闭反作用工质室 |
| C-20-M / C-20-A | `art/spacecraft/medium/c20_medium.blend` 的闭合舱体、服务舱、座舱、对接和 LP-2 | 同体系放大但限运力的发动机、少量供给护罩/标识；保留化学应急返回/姿控接口 |
| 地面服务附件 | 现有墙面控制器、输入/能源仓、伸缩臂与试车设施 | 小型封闭流体柜、聚焦器更换位、贴在现有墙面的魔法/星能接口面板 |

P-01 保持 HV 化学原型，不为每个家族重做所有火箭。先做 L-10 两个无人变体，再决定 C-20 载人变体；不重做 LP-2 整座塔，不新增魔法超重型箭。

保持 MC 的方形/棱面主轮廓与已有曲面组件，不用密集小方块拟合喷管。暗色金属、浅色隔热件为主；神秘使用少量紫色符文/暖色内核，星能使用乳白水晶/冷白导光，不把整箭染成发光糖果色。

所有储箱、发动机承力结构、级间端盖继续闭合；喷管有内外壁，只有设计的喷口开口。替换件保留原点、装配面、分离缝、喷口与脐带硬点。重新生成其碰撞和封闭性检查，不改变舱门落脚点、座舱、对接口、电梯或玩家出口。

尾焰分大气/真空、点火/稳定/关机阶段；神秘短焰加受控符文，星能细长亮芯，不以透明大平面遮住整枚火箭。原版路径必须可见且功能完整，Oculus/RocketFlow 只增强发光和合成。禁止近距离透明排序、共面闪烁、把轨道天空染灰、按世界日夜整体压暗箭体。碰撞与任务逻辑不能依赖 Shader 是否启用。

后续资产交付包括变体 `.blend`、OBJ/MTL/纹理、部件 manifest、总装/发动机近景/分离渲染图；客户端截图验收另列，不能用 Blender 预览代替实际尾焰和光影验证。

## 10. 小步开发顺序

每一步单独提交；普通编码可给 OpenCode Hy4，额度不足再用 LongCat。根代理负责推进与质量账本、外部边界、渲染和最终审核；同时最多两个 subagent。不要把整份计划一次丢给编码模型。

| 步骤 | 范围 | 交付与完成条件 |
| --- | --- | --- |
| A0 工件与配置 | 只整理独立 GCYR + Pollution + TC4R + 星辉 profile 与可选门禁 | 精确依赖清单、哈希、版本检查与诊断；不先改现有运行目录 |
| A1 推进资料 | 先抽取现有化学 profile，补实际货物质量与补给燃料分离 | 旧化学 NBT/配方/行为保持；计算和扣除共用资料，不能仅编译就声称等价 |
| A2 两种低阶混合液 | EV 制备与模块配方、POLICY、研究/无人试验入口 | 原料可达性与成本表，服务端拒绝 HV 提前解锁、错误流体及越级任务 |
| A3 L-10-M 最小闭环 | 神秘无人箭、装载、发射、进入已有轨道、返回与回收 | 不用新增世界；保存、限运力、退料、返程余量和一次性证明完整 |
| A4 L-10-A 与模型 | 星能同一闭环，两套发动机资产 | 不依赖在途星座/远程节点；原版/Oculus 渲染分别交付截图与证据 |
| A5 站点轻后勤与 IV | 复用已有 SUPPLY/REPAIR、复用维护与 IV 小型地月权限 | 发射自身燃料不替换货物燃料；不越权访问别人的站，不允许大型站体使用魔法驱动 |
| A6 C-20 与扩展玩法 | 完成无人返回资格后再接载人变体；样品/观测/污染逐项加入 | 不绕过真空/载人认证、生命保障、母站授权与舱门安全；LuV+ 拒绝该推进家族 |

开发顺序先 A0/A1，再做两种燃料，不先堆模型。初次实现若仍只允许编译，就明确标记 **COMPILED ONLY / 未运行验证**；只有后续获准并真正跑完相应流程，才提升对应项验收状态。

后续验证清单，**本轮未执行**：已有 GCYR 主线化学回归、实际配方注册与可达性、EV/IV 成本、错误流体/混装/输出满、重启与重复结算、越级任务与转移中重载、带真实载荷积分、返航储备、站点隔离、无人与载人分别闭环、原版与 Oculus 尾焰/天空/近景材质。缺模组的类加载边界保留设计要求，但当前优先验证带 GCYR 的实际组合，不重新安排用户已取消的“无 GCYR”启动验收。

## 11. 源码索引

这些是本轮核对依据，不是运行测试记录。链接相对于本文件所在目录。

| 事实 | 依据 |
| --- | --- |
| 现代依赖与 TC4R 20772 | [gradle.properties](../../Pollution-Unofficial-1.20.1/gradle.properties)、[mods.toml](../../Pollution-Unofficial-1.20.1/src/main/resources/META-INF/mods.toml) |
| 三种已有燃料、附属模组门禁 | [MagicFuelRecipes.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/MagicFuelRecipes.java)，76、104、133 行；[GCYRRocketFuels.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/GCYRRocketFuels.java)，24、33 行；[GTNNRocketFuels.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/GTNNRocketFuels.java)，63、81 行 |
| 魔法设施隐藏成本 | [InfusionRecipes.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/InfusionRecipes.java)，363、607、670 行 |
| 能量要素及供液 | [PollutionAspectMapping.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/api/magic/PollutionAspectMapping.java)，61 行；[CompoundAspectRecipes.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/CompoundAspectRecipes.java)，54、117 行；[InfusedExchangeMachine.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/common/machine/multiblock/magic/InfusedExchangeMachine.java)，70 行 |
| 当前星辉生产、低阶与高阶组件门槛 | [AstralIntegrationRecipes.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/AstralIntegrationRecipes.java)，47、71、132、165 行；[PollutionRecipes.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/PollutionRecipes.java)，73 行 |
| 工业光井真实代理逻辑 | [AstralNativeRecipes.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/loaders/recipes/AstralNativeRecipes.java)，39、48 行 |
| 原生星能注册、光井和天空判断 | [FluidsAS.java](../../AstralSorcery-1.20.1/src/main/java/hellfirepvp/astralsorcery/common/lib/FluidsAS.java)，23 行；[TileWell.java](../../AstralSorcery-1.20.1/src/main/java/hellfirepvp/astralsorcery/common/tile/TileWell.java)，102、126、200 行；[MiscUtils.java](../../AstralSorcery-1.20.1/src/main/java/hellfirepvp/astralsorcery/common/util/MiscUtils.java)，606 行 |
| 工业污染与 TC4R 区分 | [PollutionEngine.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/api/pollution/PollutionEngine.java)、[TC4RBridge.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/compat/tc4r/TC4RBridge.java)、[WorkableMultiblockPollutionMixin.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/mixin/gregtech/WorkableMultiblockPollutionMixin.java)、[PollutionConfig.java](../../Pollution-Unofficial-1.20.1/src/main/java/meowmel/pollution/PollutionConfig.java) |
| 需要抽取的 Astra 化学推进与后勤 | [HvVehicle.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvVehicle.java)、[HvFlightComputer.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvFlightComputer.java)、[HvGroundMachine.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/gt/HvGroundMachine.java)、[StationLogistics.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/station/StationLogistics.java) |

## 12. 首轮设计记录

本节记录首轮规划时的范围。首批代码、配方和航路见第 13 节。

第一项编码任务应是 **A1 中的化学推进资料抽取与补给/运载燃料分离**，其前置工件准备按 A0 处理。先保住现有 HV 化学首航、母站与登月闭环，再以 L-10 神秘无人型做第一个 EV 平替，不先制作“后期魔法超重型”。

## 13. 首批实现（2026-12-10）

神秘配方检查 TC4R，星辉配方检查 Astral Sorcery。两条路线各自可用。安装 Pollution 后可以使用火元素碎片、能量与秩序要素流体制备神秘推进剂，也可以用 Pollution 的基础星辉透镜制作聚焦器。航标另需 Pollution 和 Botania，后者为捆绑版的亚尔夫海姆地形生成提供方块。注册表缺少对应材料时，相关配方整条跳过。

| 模块 | 专用材料与工艺 | 推进剂装载量 |
| --- | --- | ---: |
| 神秘 EV | 神秘锭、魔尘、不锈钢与密封件制成喷注器，再配 EV 泵、传感器和储箱板 | 23,000 mB |
| 神秘 IV | 用神秘锭、IV 泵和钨钢升级 EV 发动机 | 22,700 mB |
| 星辉 EV | 初阶玻璃透镜、岩晶和银制成聚焦器，再配 EV 泵、传感器和储箱板 | 22,000 mB |
| 星辉 IV | 用调谐岩晶、IV 传感器和钨钢升级 EV 发动机 | 21,750 mB |

原生神秘推进剂在 EV 搅拌机消耗乙醇、魔尘及火和秩序碎片。星辉推进剂在 EV 搅拌机消耗等量的液态星能与蒸馏水。四个载荷上限由既有 L-10 无人舱包络决定。发射需要轨道研究资格，在 LP-1 输入总线放入 L-10 套件和对应发动机，选择相应的组装按钮。向推进剂输入仓注入对应混合液，并充入电力。更换推进方案时先清空输入仓中的旧燃料。魔法混合液包含工质，独立液氧预算为零。飞控保存版本化推进方案及剩余燃料，旧飞船档案按化学方案读取。

分别完成两种 IV 发动机的无人入轨、返航与地面回收后，玩家在主世界持亚尔夫海姆航标右键即可进入 `pollution:alfheim`。航标由神秘喷注器、星辉聚焦器、IV 传感器、钨钢与月光树脂在 IV 装配机制造。航权来自玩家的真实任务账本。航标预载区块后检查落脚点，返程回到主世界的出发区域，航标遗失时可在亚尔夫海姆执行 `/astra alfheim return`。Pollution 的原生门仍通向地下世界。

精灵尘和妖精石英分布更广，龙石居中，源质金属的矿脉权重更低。这些资源保留为到达后的探索奖励。上游维度、矿脉和原生门以捆绑版对应提交为准。[维度定义](https://github.com/MineRealms/Pollution-Unofficial-1.20.1/blob/e2a6b8b4f04f48adac73a6187eaeee193482146d/src/main/java/meowmel/pollution/dimension/PollutionDimensions.java) · [矿脉权重](https://github.com/MineRealms/Pollution-Unofficial-1.20.1/blob/e2a6b8b4f04f48adac73a6187eaeee193482146d/src/main/java/meowmel/pollution/dimension/worldgen/PollutionOreVeins.java#L125-L137) · [原生传送门](https://github.com/MineRealms/Pollution-Unofficial-1.20.1/blob/e2a6b8b4f04f48adac73a6187eaeee193482146d/src/main/java/meowmel/pollution/common/block/tile/PortalBlock.java#L101-L155)

### 验证结果

离线 Forge 构建和四种推进方案的飞控断言通过。整合包专用服务端查询到全部 11 条格雷配方，并实际完成两种 IV 方案的 LP-1 装载、无人入轨、返航和回收。神秘 IV 的任务记录经服务器重启保留。同一玩家完成两种任务后通过亚尔夫海姆准入检查，资格不会转给其他玩家。服务端已生成亚尔夫海姆区块，实体客户端持航标往返尚未验证。

同一构建产物在缺少 TC4R、Astral Sorcery、Pollution 与 Botania 的专用服务端正常启动，亚尔夫海姆返航指令未注册。

## 14. 轨道魔法工业与裂缝远征

S-0 空间站可在 HV 后期搭建和投运。轨道魔法从 EV 开放，LuV 开放裂缝远征。设备安装在站主已完成调试且正常运行的 S-0 空间站，距离锚点最多 32 格。轨道工艺保留 100,000 EU 的站点服务储备。星辉观测和神秘炼金分别按模组启用。

### 轨道观测

EV 格雷装配机使用原生天文台、EV 传感器与发射器、钛板和液态星能制造轨道观测仪。安装 Pollution 时，也可以在 LuV 装配机消耗该模组的高级透镜和调谐晶圆来制造同一台设备。

在外露甲板放置观测仪，把玩家制作并调谐的天辉聚能水晶放在设备正上方，保留无遮挡的光路。站主须到达星辉虹彩祭坛阶段、已调谐自身并发现水晶对应的星座。星能桶可直接注入，也可从流体管道输入。空手潜行右键启动或取消，普通空手右键查看进展或领取成品。

每秒采样消耗 50 mB 液态星能和 8,192 EU，通常需要积累 20 点曝光。Rocket 服务端参考轨道进入行星阴影时，每秒积累两点，完整观测最低消耗 500 mB 星能和 81,920 EU。结果写入轨道星谱和服务端任务账本。

### 真空炼金实验舱

EV 格雷装配机使用进阶炼金构件、EV 传感器与流体泵、钛板制造轨道温控器。舱体建在前甲板右侧，以下坐标以 S-0 锚点为原点。主控方块位于锚点东一格、高一格。

| 部位 | 相对位置 |
| --- | --- |
| 舱内空间 | X 9～13、Y 1～4、Z -5～-2 |
| 地板和顶板 | Y 0 和 Y 5 |
| 四周气密墙 | X 8 和 14、Z -6 和 -1 |
| 轨道温控器 | (11, 1, -4) |
| 荒古炼金炉核心 | (11, 2, -4) |
| 可选向下投料的投掷器 | (11, 4, -4) |

完成研究 `ADVALCHEMYFURNACE` 后，站主在密封舱内空手右键温控器以绑定相邻的原生炉芯。原生炉完成低温批次时，温控器扣除 512 EU 并最多缩短 25 tick 的冷却。炉芯的 Vis 和源质结算保留原生行为。带回本站的裂缝回响后，每批温控电费降至 384 EU。

### 裂缝远征

在甲板放置 LuV 轨道裂缝门。站主须完成 TC4R 的外域与元始珍珠研究、在同一空间站完成过付费炉芯处理，并备好充电的舱外服。手持试剂右键开启，扣除一份试剂和 1,250,000 EU，窗口内再右键入场。同站完成过星辉观测可将入场时间由 30 秒延至 60 秒。

进入后依次激活西侧琥珀、东侧紫色、北侧青色封印，再使用样本台。使用返航信标并安全返回后，领取一次裂缝回响。入场窗口关闭后仍可使用信标或在裂缝内执行 `/astra rift return`。若出发站无法安全落脚，返程会转送至主世界。

### 实机验收

在预置研究和硬件的隔离整合客户端存档中，确认 5 条格雷装配配方可查询。实际用原生星能桶加注并领取星谱，荒古炼金炉实际处理煤炭并结算 512 EU。玩家经裂缝完成三道封印和采样，返航信标加载区块并将玩家送回出发轨道站。重新载入存档仍能读回星谱、炼金和回响记录，原生炉的下一批温控实际扣除 384 EU。四张截图均从该客户端拍摄。

离线 Forge 构建通过。同一发布 JAR 在缺少星辉、TC4R、Pollution 和其他魔法附属的专用服务端正常启动并退出。

档位调整后，整合包专服确认 S-0 站体、主控、建站套件、C-20 套件和投运转移级的装配配方均为 HV 480 EU/t。使用预置原料，两台实际 EV 装配机分别制出了轨道观测仪和温控器，两条配方均为 1,920 EU/t。裂缝门、试剂和 Pollution 高级光学配方仍为 LuV 30,720 EU/t。

### 像素贴图与渲染

运行 `python tools/build_orbital_magic_textures.py` 重绘贴图。脚本使用 Pillow 按整数坐标绘制轮廓、刻线与高光，方块面和物品图标使用 16×16 像素，裂缝特效使用 32×32 像素。用原始尺寸审查图标的辨识度，放大时使用最近邻采样。

观测仪星图、温控器热流和裂缝门台面各自使用纵向动画精灵条和 `.png.mcmeta`。裂缝主体和符文环由客户端方块实体渲染器绘制，跟随门的 `lit` 状态，使用 Minecraft 自带的实体自发光着色器，并写入深度以参与轨道天空的遮挡合成。检查光影兼容性时，应在相同机位对照门的关闭与开启状态，再切换光影包比较裂缝、符文和遮挡。

用旧空间站存档的副本在 Forge 1.20.1 客户端实拍。关闭光影与开启 Oculus 1.8.0 / RocketFlow 时，裂缝主体和双层符文环均可见，关闭门时两者均随之消失。两种模式下也拍摄了观测仪与温控器的工作状态。
