# NeoForge 文明附属移植与续修验收

日期：2027-01-01。代码从主线 `adb3a7b5` 和文明附属迁移分支合并，修复工作在 `port/neo-bandfolk-parity` 完成。本文区分文明附属、IA 主模组和运行环境；旧报告不能代替本次验证。

## 实现范围

| 范围 | 本次处理 |
| --- | --- |
| 文明附属玩法 | 合入高级工单、格雷教学与试车、工厂托管、产线蓝图、施工、基地发展、月球常备和居民表达系统；保留 NeoForge 的物品组件、注册和网络适配 |
| 物品与存档 | 使用注册表提供器保存物品；编辑后写回 `CUSTOM_DATA`；读取旧 `WorkOrder` 后以 `CrewOrder` 覆盖同名字段，旧 `Keep` 列表转换为当前保留量结构；再次保存只写当前格式 |
| 原有实体与结构 | 仅在没有 `NeoForgeData` 时导入旧 `ForgeData`，恢复城邦结构中守卫岗位等元数据；没有提供整个 Forge 世界的转换器 |
| 召回与掉落物 | 召回落点使用目标维度的寻路上下文，避免按来源维度误判；工人不拾取设有原版 `Owner` 的物品，过期工作预约也不能绕过归属 |
| 教学与守卫 | 两版教学候选不再被前八条配方截断；双箱另一半视为同一可见容器，仍要求看见操作者并满足朝向和距离限制 |
| 主模组桥接 | NeoForge `CrewPort` 接入居民问答、目击与转述、捐助、太空服检查和消耗、月面工作、登船与返回；拒绝分支不消耗物品或座位 |
| 载人随航 | NeoForge C-20 与着陆器各允许两个获队长授权的 NPC 座位，保留玩家座位；转移保留 UUID 和授权；出舱先检查所有落点，避免只放下一半乘员 |
| 月面环境 | 两版在没有天体目录绑定时，已知 `gcyr:luna` 仍按无氧、零气压处理；实际受控舱室和有绑定的星球环境优先使用原有规则 |

居民捐助只消耗一件被接受的物品，不改变工单；钱包上限、物品组件和拒收不扣物品均有测试。着陆器失败恢复遇到旧档缺少着陆点时，不再直接解引用空值。

## 服务端验证

证据是开发机 `.local-cache/smoke/` 下各独立测试目录的 `build.log` 与 `1.log`，不随发布包提交。未重跑已经通过且未受后续修改影响的全部历史用例。

| 验证 | 结果与证据 |
| --- | --- |
| NeoForge 主模组最终构建 | `:1.21.1-neoforge:assemble` 通过，包含最后的月球环境修复 |
| Forge 完整开发环境回归 | `forge-port-final/1.log`：8/8，通过；含真实 GT 依赖、双箱守卫、月球供氧、工单交付、召回、城邦和楼梯跟随；进程退出 0、各维度保存完成 |
| NeoForge 双箱与月球工单 | `neo-port-final/1.log`：2/2，通过；GT 加工、维修、补氧、月面任务和返回账目使用实际实现 |
| NeoForge 不装 IA 与 GT | `neo-port-standalone/1.log`：3/3，通过；旧工单两次读写、物品归属和双箱守卫；进程退出 0 |
| 前轮中断后未执行的批次 | `neo-port-unrun/1.log`：137 项执行完，133 项当轮通过；四项失败逐项处理，后续见本表和下一行，不能把该日志直接写成 137/137 |
| 剩余四项的复核 | 装甲车驾驶与封闭仓库绕行在 `neo-corrected-order/1.log` 已通过；另外两项在 `neo-port-final/1.log` 通过 |
| 召回、城邦和楼梯续修 | `neo-recall-city-fix/1.log`：4/4，通过 |
| 新增问答与座位 | `neo-pack-crew-social-5/1.log` 的捐助、目击转述、双 NPC 座位和堵塞出舱四项通过；跨维度往返在 `neo-crew-crossdim-final/1.log` 单独修正测试玩家后 1/1 通过 |
| 旧存档回归 | `neo-port-migration/1.log`：2/2，通过；最终独立附属运行再次覆盖 |

NeoForge 月球用例使用 `gametest.py --test-moon` 创建隔离的平坦 `gcyr:luna`。GameTest 服务器从 `minecraft:flat` 预设构造维度，单独加入维度 JSON 不足以载入，因此夹具同时提供测试用预设。该模式不覆盖已提供月球的模组，也不验证 GCYR 的自然生成、地形或正式环境目录。

复现入口（仓库根目录，依赖路径用本机已构建 JAR 替换）：

```powershell
py tools/server_fixtures/smoke/gametest.py --loader forge --project : --namespace bandfolk --game .local-cache/smoke/forge-check --shards 1 --only 'onlyGuardMarkedContainers|paidRepairAndLocalOxygen|resumeAndDeliver|simultaneous|trialReceipt|residentFollowsStairsBothWaysPastAnOpenLedge|desertCityGeneratesSandstoneDistrictAndOasisCourtyards|recallStaffFindsASavedHandAfterItsChunkUnloads'
py tools/server_fixtures/smoke/gametest.py --loader neo --project :astra-civilization --namespace bandfolk --game .local-cache/smoke/neo-alone --shards 1 --only 'legacyOrdersAndComponentReservesSurviveTwoReloads|crewLootNeverOverridesAnItemsPickupOwner|onlyGuardMarkedContainers'
py tools/server_fixtures/smoke/gametest.py --loader neo --project :astra-civilization --namespace bandfolk --game .local-cache/smoke/neo-moon --shards 1 --only 'onlyGuardMarkedContainers|paidRepairAndLocalOxygen' --test-moon --mods <GTCEu-JAR> <KubeJS-JAR> <Rhino-JAR> <IA-JAR>
```

## 手工适配审计

`b581f901` 起文明附属和 IA 主模组的 `NpcAid` 都改为由共享模板 `forge/gradle/shared/NpcAid.java.template` 生成（当前 552 行），原先 448 行的附属手工版和 163 行的主模组手工版已删除。仍需随共享模板手工同步维护的只剩 `NpcMedicine` 与 `NpcStorageLids`：`NpcMedicine` 保留药水安全检查、剂量评分、容器归还和装备选择，改用 1.21 组件与属性 API；`NpcStorageLids` 保留双箱、木桶、延迟关闭、区块重载及卸载处理，改用 NeoForge 事件。

IA 主模组先前的 `NpcAid` 缺口（缺求援、同伴借药、取药路线比较、现场救护）已随上述模板化闭合：NeoForge 侧生成同名 552 行类，主模组本地 `NpcAidMemory` 桥接到 `AstraResidentSocial` 日志，`ResidentSocial` 实现了 `NpcAid.Signals` 全部六个回调（`surveyAid`、`scanAid`、`holdAid`、`respondToAid`、`callForAid`、`suppliedBy`）及 `careCost`。2027-01-02 在 `main@06ea409a` 上复测：Forge、NeoForge、NeoForge 文明附属三端 `compileJava` 均通过；专项 `residentMedicalRelay268` Forge 1/1、NeoForge 1/1 及连续 3 次 3/3 通过（均 exit 0）。复跑 NeoForge 主模组用例的命令：

```powershell
py tools/server_fixtures/smoke/gametest.py --loader neo --project :1.21.1-neoforge --namespace immersiveastra --game .local-cache/smoke/neo-aid --shards 1 --only 'residentMedicalRelay268' --mods <GTCEu-JAR> <KubeJS-JAR> <Rhino-JAR>
```

该专项通过只证明主模组居民救护链路，不等于主模组其余居民行为已完全对齐。

## 尚未完成

- NeoForge 账册、装备页、雇佣指南、实体渲染及可见动作虽已有移植和编译结果，本轮没有启动客户端验收；未提供新截图，不标记为实机通过。
- 真实 GCYR 月面、玩家完整地月航程、真人多人、FTB Teams 联机、NeoForge TaCZ 成品运行及正式整合包仍待验收。
- IA 主模组按相对源码路径对比（`06ea409a` 复核），Forge 739 个 Java 文件中仍有 292 个在 NeoForge 和 common 没有同路径文件。类名差异和生成源码可能解释其中部分，不能当作缺失功能数量；居民救护 `NpcAid` 已模板化对齐，其余仍需按功能核查，尤其对接舱、渲染与 Mixin。
- 历史 `redirectIntactBillBeforeTicketOnly` 曾偶发失败，后续多次通过但未定位根因，保留观察项。
- 当前开发机 C 盘约余 2.61 GiB、H 盘约余 49.81 GiB；测试临时目录设在 H 盘，并串行运行重型实例。未删除其他工作区或用户存档。
