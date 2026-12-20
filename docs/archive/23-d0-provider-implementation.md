# D0 行星后端解耦实现

日期：2026-12-08。底层实现提交 `db761cd`；含 GCYR 的完整地球往返、reload、非法 ACK、关闭接管和恢复配置后的保存重进均已验证。后续提交补齐云雨开关和验收记录。

## 范围

本轮实现中立天体目录、GCYR 适配器、世界选择固定、服务端快照、客户端确认、运行时 Mixin 委托，以及 GT 装填端口。没有引入新的生存出航限制；默认地球上升参数、Y8000 交接、GCYR 轨道 Y600 保持既有行为。

GTOCore 是源码与内容的吸收来源。后续空间站、太阳能和研究代码采用时，移植到本项目核心及 GTM 7.5.3 接口，保留来源、版权与许可证。本项目没有 GTOCore/Odyssey 兼容适配器；本轮也尚未移植这些玩法。

Ad Astra、双装融合、实物空间站和科研任务仍按 [21 号路线](21-orbital-industry-roadmap.md) 后续实施。

## 代码边界

`core/body` 和 `core/feature` 路径相对 `common/src/main/java/cn/minerealms/ImmersiveAstra/`。其余路径相对 `forge/src/main/java/cn/minerealms/ImmersiveAstra/`。

| 入口 | 职责 |
| --- | --- |
| `core/body/BodyId`、`BodyDefinition` | 中立天体标识和物理/环境数据；拒绝非有限数与非法范围 |
| `core/body/DimensionBinding`、`BodyCatalog` | 配对地表与轨道、边界高度、环境及地球视觉标记；验证重复/缺失配对；固定字段顺序生成 SHA-256 |
| `core/body/PlanetProvider`、`DestinationResolver` | 适配器导入数据、解释任务物品；未注册目标不能作为有效芯片目的地 |
| `compat/builtin/BuiltinPlanetProvider` | 既有主世界与 `immersiveastra:space` 调试路线 |
| `compat/gcyr/GcyrPlanetProvider` | 读取 GCYR PlanetData 和旧芯片键 `gcyr:current_planet`；核心不保留 GCYR Planet 对象 |
| `dimension/PlanetRegistry` | 既有服务端路由门面；客户端使用独立的 `clientRoute`、`clientEnvironment` |
| `core/feature/IntegrationProfile`、`IntegrationSnapshot` | 有界 NBT 快照，包含 schema、epoch、revision、目录 hash、功能选择和诊断 |
| `platform/forge/IntegrationService` | 数据就绪后导入目录、保存选择、重载、握手、清理和诊断 |
| `network/IntegrationNetwork` | 服务端签发快照；客户端仅确认当前 epoch/revision/hash；服务端收包限速 |
| `compat/GcyrCompatibility` | 从已安装 GCYR jar 读取 ASM 方法签名；不初始化目标类；记录实际 Mixin 应用 |
| `core/resource/GroundResourcePort` | 不含 GT 类型的地面燃料/氧化剂/能源提取接口 |
| `compat/gt/StockGroundResourcePort` | 真实 GTM 液体模拟/提取和 EU 提取；保留 27/29/33 端口及既有速率 |

`RocketEntity`、GT 发射场和地球视觉通过上述契约读取数据。旧 `gcyr/GcyrPlanets` 保留为服务端 API 委托，不再直接访问第三方 PlanetData。

集成服务器中服务端与客户端目录也分别存储；音效、尾焰和天空使用客户端收到的快照，避免只在单机有效。

## 世界选择与配置

实际配置位于 `<save>/serverconfig/immersiveastra-server.toml`：

```toml
planetBackend = "AUTO"
replaceGcyrRockets = true
adaptGcyrCabin = true
earthOrbitVisuals = true
```

`AUTO` 对新世界优先选择已安装的 GCYR，否则使用 builtin。首次成功解析后，将后端和目录写入主世界 `data/immersiveastra_integration.dat`，schema 为 1。已有世界继续采用其保存的选择；直接改为另一后端会被拒绝，需要未来的显式迁移工具。

删除、重命名或改变已保存的维度配对与边界，也需要迁移。普通 reload 失败时保留上一份有效目录与功能选择并报告错误；首次初始化失败只开放 builtin 调试目录，不发布半套 GCYR 绑定。

启动阶段仅确定可用 Mixin 集合。已经应用的注入在执行时查询当前世界 profile；未选中的火箭、舱内环境和天空接管透传原行为。客户端断开连接时清理 profile，并恢复 GCYR 原天空映射。

关闭视觉接管时，原版云、降雨渲染和雨滴更新也不再受我方高度裁剪。三个开关的本轮验证使用保存退出后修改配置、再启动的方式；没有据此宣称文件监听热修改已通过。

服务器每次启动生成新 epoch，重建递增 revision。只有准确确认当前快照的连接才能开始跨界准备或提交；未确认时每 100 tick 重发。确认包不能通过超大 revision/不同 hash 提前获得放行。每次重建都会终止旧交接租约并重新同步。

诊断命令：`/ia op integration`，权限等级 2。输出有效后端、目录 hash、确认数量、预检结果、实际应用的 Mixin 和失败原因。

## 固定验证基线

| 项目 | 本轮目标 |
| --- | --- |
| Minecraft / Forge / Java | 1.20.1 / 47.4.29 / 17.0.18 |
| GTM | `gtceu-1.20.1-7.5.3.jar` |
| GCYR | `gcyr-1.20.1-0.2.9-SNAPSHOT+20260908-160032-2c5f875.jar` |
| GCYR SHA-256 | `828e0c5595cdeb6bafdd906d4d108b4c9ed2be3eb2f701c7e83cf0153406668e` |
| 渲染组合 | AssimpLoader、Embeddium 0.3.31、Oculus 1.8.0、RocketFlow_ROCKET |
| 测试 profile / 存档 | `.local-cache/gcyr-client` / `New World`，既有独立测试场 |
| 最终测试 jar SHA-256 | `31d71c731d567587abb951a9dd2849e7ab3babb61c1316c099f458ba251f80da` |

Mixin 注入均为 HEAD 可取消；天空映射注册为 TAIL，ClientLevel effects 为 RETURN。第三方目标 `remap=false`，Minecraft 目标保留项目既有 MCP/SRG 双入口。

| 组 | 目标与签名 | 实际注入类 |
| --- | --- | --- |
| 火箭 | `RocketScannerMachine.setRocketBuilt(Z)V` | `RocketScannerMachineMixin` |
| 火箭 | `RocketEntity.startRocket()V`、`goToDestination()V` | `RocketEntityLaunchMixin` |
| 舱内 | `EntityOxygenSystem.oxygenTick(LivingEntity,ServerLevel)V` | `CabinOxygenMixin` |
| 舱内 | `EntityTemperatureSystem.temperatureTick(LivingEntity,ServerLevel)V` | `CabinTemperatureMixin` |
| 天空 | `ClientModSkies.register()V` | `EarthOrbitSkyMixin` |
| 天空 | `ClientLevel.effects()` / `m_104583_()` | `EarthOrbitEffectsMixin` |

预检直接从 Mod 文件资源读取字节码。第一次启动发现 ModLauncher 拒绝未转换字节码接口，已改为此方案；修正后 6 类均实际应用，三个预检组通过，失败列表为空。

## 验证命令与证据

```powershell
python -B -m unittest discover -s tools/tests -p test_optional_boundaries.py -v
python -B tools/check_optional_boundaries.py --json
# 在 MDK 目录执行
.\gradlew.bat build --offline --no-configuration-cache
# 以下在仓库根目录执行
python -B tools/launch_production_client.py --game-dir .local-cache/gcyr-client --stage-mods --validation-bridge --world "New World"
python -B tools/provider_contract_probe.py
python -B tools/run_provider_mission.py
# 以下各项按测试前提分别执行；inactive 需先退出并关闭三个接管 flag。
python -B tools/provider_lifecycle_probe.py status
python -B tools/provider_lifecycle_probe.py invalid-ack
python -B tools/provider_lifecycle_probe.py reload
python -B tools/provider_lifecycle_probe.py inactive
# 恢复默认 flag，保存重启后执行。
python -B tools/provider_lifecycle_probe.py restart
```

本轮按用户要求直接测试含 GCYR 的客户端，跳过无 GCYR 启动测试；不把它记为已验证。

| 检查 | 当前结果 |
| --- | --- |
| 边界检查器的 10 项测试 | 通过 |
| 13 个核心/消费者源码的可选依赖边界检查 | 通过，0 违规；该检查为词法检查，不替代类链接验证 |
| 离线 build | 通过；Gradle 没有 Java 单元测试，不能把 `test NO-SOURCE` 当运行测试 |
| GCYR 启动与 6 个 Mixin | 通过 |
| 14 个绑定、NBT/hash 往返、非法参数、重复/旧绑定丢失拒绝、芯片目标 | 通过 |
| 服务端/客户端 epoch、revision、hash、profile、环境一致性及 ACK | 通过 |
| GT 实际装填、多级上升、GCYR 入轨、生存舱内保护、返回与着陆 | 通过；完整任务 524.94 秒、147 次采样，乘员保持 20 血 |
| 飞船与任务连续性、双向交接 | 通过；飞船和任务 UUID 前后一致，双向各 25 区块 ready 并确认 |
| 正常轨道与尾焰截图 | 已查看；轨道黑空、星点与地平线可见，上升段尾焰可见 |
| reload 重新确认 | 通过；同 epoch、同 hash，revision 2 → 3，重新 ACK 后 ready |
| 非法 ACK | 非法 epoch、`Long.MAX_VALUE` revision、错误 hash 均拒绝；正常 ACK 后恢复 ready |
| 冷启动关闭三个接管 flag | 通过；三个 flag 均 false，GCYR 原天空映射恢复 |
| 恢复默认配置后重启 | 通过；epoch 更新，目录 hash 和 profile 保持一致，重新 ACK |
| 保存重进后的任务与设施 | 通过；返回舱保持 LANDED，生命值 20，飞船/任务 UUID 保留，发射场仍成型并启用 |

运行报告保存在 `.local-cache/provider-contract-validation.json`、`.local-cache/provider-mission-validation.json`、`.local-cache/provider-lifecycle-validation.json`。阶段截图为 `.local-cache/gcyr-client/screenshots/launch-complex-provider-*.png`。该任务脚本仅在既有独立测试场准备船只并清理旧测试残留，随后使用正常装填、倒计时、任务状态机和服务器 tick，不缩短飞行阶段。

完整任务依次覆盖 GT 装填、组装、登船、多级发射、`gcyr:overworld_orbit` 入轨、生存舱内保护、离轨、服务舱分离、再入、开伞和着陆。最终可见客户端留在该测试存档的已着陆返回舱内，默认接管配置已恢复，玩家为创造模式。

本轮验证的是既有地球任务在 D0 解耦后的运行闭环。逐级资源守恒、其他星球往返、独立专服和多人高延迟仍未验证；空间站、研究和 Ad Astra 尚未实现。

## 下一步

1. D1：把现有地球固定半径/MU、上升剖面与再入规则改为天体参数；目前 GCYR 非地球目录明确标为轨道参数估算，不能据此宣称月球/火星动力学完成。
2. D1：逐级资源账本，消除原型燃料下限和时间驱动的免费推进。
3. D2：吸收 GTOCore 的空间站/太阳能设计，落实本项目自己的实物方块站、站点保存、气密与供能接口。
4. D3-D4：站内任务授权、补给事务、地月往返；再接 GT 扫描/研究和 GTNN/GTCA 产线。
5. D8-D9：Ad Astra 单后端和双装融合。当前没有装载该适配器，也不改写 GCYR 原始源码仓库。
