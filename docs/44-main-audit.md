# main 实现审计与待办

审计基线 `87aed0e`，日期 2026-12-11。范围包括最近交付的 C-20 自动货运、返航对接、遥测与工作流、S-0 扩建、重型电梯、相关文档和构建。下表的行为来自源码调用路径，异常场景的专服复现列在回归计划中。

## 本次修复对应项

| 审计范围 | 修复后的行为 |
| --- | --- |
| 运单期限与取消 | 发射准备、倒计时和点火阶段检查期限。到期或取消时关闭原运单，将预留货物写回原发货端，释放运力。 |
| 靠泊和签收 | 上行接收失败最多等待 2,400 游戏刻，之后携货返航。下行提货、地面签收与回收分别记账。 |
| 历史记录 | HV 活跃任务和 S-0 在途任务按当前任务计数。S-0 终态记录保留归属、回执和重复结算保护，释放空货舱数据。 |
| 地面和轨道电梯 | 普通电梯可从地面提交蓝图材料。重型电梯支持 S-50 面板和工作流发单，累计建材触发轨道 GT 终端自动施工。施工检查障碍，重建原地面主控时保留账本。 |
| 编辑与发布 | 运行状态回包更新日志和版本，保留工作副本。发布检查执行路径的必填参数和设施。等待有截止时间，导入格式错误会返回明确提示。 |
| 高阶遥测与无人值守 | LuV 起检查目标研究数据。启用的流程可维护中心、已绑定设施和信号端口的短期区块加载。方案可取消运行并删除。 |
| S-50 回收 | 按飞船 UUID 持久化回收状态，工作流可查询该发射台过去完成的回收。 |
| 遥测设施配方 | GT 装配机分别用集成电路 6、7、8 选机壳、控制台和机柜，防止同类输入相互覆盖。 |

专服复跑入口在 [货运、电梯与遥测回归](../tools/server_fixtures/orbital_freight/README.md)。

## 基线发现的缺口

| 优先级 | 场景 | 当前行为与待办 |
| --- | --- | --- |
| P1 | 固定运单在发射前等待过久 | 发单期限只在尚未建立运单时检查。已预留的运单可以在工作流超时后继续等待补给，补齐推进剂后仍可发射，并一直占住同航线的运力。补发射前过期和撤销，保留明确的退货与回执语义。[FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L484) · [FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L703) · [WorkflowProgram.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowProgram.java#L179) |
| P1 | 上行飞船已靠泊，轨道仓突然满仓或被拆 | 到泊之前有接近超时。到泊后会反复尝试卸货，未找到可替代接收位置时会一直停泊；活动运单还会阻止改绑。补安全离泊、改签或可恢复的人工处理。[HvRocketEntity.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvRocketEntity.java#L441) · [FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L294) · [FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L929) |
| P1 | 下行红石流程等待 `signed` | C-20 在轨道提货时就记录飞行任务操作完成，`signed` 随即可以成立，地面还没有收到货。用实物签收回执驱动到货事件，保留轨道提货的独立事件。现有玩家图可选「等待货运单 → 货物已签收」。[FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L853) · [FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L880) · [WorkflowEnvironment.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java#L260) |
| P1 | 长期运行的公共服务器累积 4096 条历史记录 | HV 飞行和 S-0 补给各有一个会被历史记录占满的账本。HV 达到上限会拒绝新飞行，即使已经没有活跃任务；S-0 账本达到上限后也会拒绝新的部署、补给和维修。归档或压缩终态记录时保留资格证明、飞船归属及重复结算保护。[HvProgramData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvProgramData.java#L71) · [HvRocketEntity.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvRocketEntity.java#L321) · [StationLogistics.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/station/StationLogistics.java#L83) · [StationLogistics.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/station/StationLogistics.java#L229) |
| P1 | 重型电梯从签收到可乘坐 | S-50 可由工作流发射并将实物建材计入账本。料齐后自动施工的是压力甲板和附属方块。轨道终端、接口、成型和激活仍由玩家完成，地面累计量和普通发射台的施工目标选项也待接入。[HeavyElevatorConstruction.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/HeavyElevatorConstruction.java#L159) · [ElevatorTerminalMachine.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/ElevatorTerminalMachine.java#L93) · [ElevatorTerminalMachine.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/ElevatorTerminalMachine.java#L136) · [WorkflowEnvironment.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java#L305) |
| P2 | 重型轨道施工遇到障碍，或地面主控被替换 | 施工游标会跳过非空气块并计入完成，清除障碍后缺格不会补建。地面主控移除后旧站点可被注销，施工工单随之移除，已签收材料缺少迁移或返还路径。补匹配蓝图的逐格验收、阻塞待修和工单恢复。[HeavyElevatorConstruction.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/HeavyElevatorConstruction.java#L235) · [HeavyElevatorConstruction.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/HeavyElevatorConstruction.java#L301) · [HeavyElevatorConstruction.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/HeavyElevatorConstruction.java#L347) · [ElevatorTerminals.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/elevator/ElevatorTerminals.java#L57) |
| P2 | 编辑工作流后点击运行或暂停 | 服务端回传保存的草稿，编辑器覆盖内存中的改动并清空撤销历史。将运行状态回复与加载草稿分开，刷新或切换方案时明确处理未保存草稿。[WorkflowNetwork.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowNetwork.java#L149) · [WorkflowNetwork.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowNetwork.java#L175) · [WorkflowScreen.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/client/workflow/WorkflowScreen.java#L44) |
| P2 | 发布缺失必填参数的图，或等待节点读不到已连接的飞船 | 发布门槛以接线检查为主，空的设施和数据输入可以通过。`wait_phase` 可在设置截止时间前因为数据缺失一直挂起。补发布语义校验、运行时错误提示和稳定的超时／失败分支，并统一处理导入 JSON 类型错误。[WorkflowNetwork.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowNetwork.java#L138) · [WorkflowEnvironment.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java#L140) · [WorkflowProgram.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowProgram.java#L123) · [WorkflowGraph.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowGraph.java#L72) |
| P2 | LuV 以上遥测中心装入空数据仓 | 研究数据参与处理器制造，中心运行门槛目前检查电力和算力。已有的 `hasTargetResearch()` 校验没有调用者。确认运行时研究门槛的设计，若启用则提供状态提示。[TelemetryCenter.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetryCenter.java#L196) · [TelemetryCenterMachine.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetryCenterMachine.java#L125) · [TelemetryCenterMachine.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/telemetry/TelemetryCenterMachine.java#L163) |
| P2 | 无人值守、停用与故障诊断 | 中心、扩展和跨维度信号端口依赖加载中的区块，站点续租集中在 `wait_until`。暂停解释器会留下已发出的运单，中心目前最多 12 个方案，缺少删除方案和取消活动运行入口。货运还需要区分部分容量不足、缺货、选定平台失效与缺电，并清理因已拆收货端留下的无效区块租约。[WorkflowNetwork.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowNetwork.java#L235) · [WorkflowSignalPort.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowSignalPort.java#L106) · [WorkflowStore.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowStore.java#L18) · [FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L501) · [FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L589) · [FreightData.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/freight/FreightData.java#L904) |
| P2 | S-50 工作流收尾 | 当前可从工作流请求重型建材发射。回收信息进入遥测历史，工作流的重型飞船分支还无法等待 `recovered`。补可持续查询的历史状态及对应事件。[WorkflowEnvironment.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/workflow/WorkflowEnvironment.java#L270) · [LaunchComplexMachine.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/LaunchComplexMachine.java#L281) |

## 实现范围与规划

- S-0 的 HV–ZPM 舱体、环境工艺、手动角色校验与 FTB Teams 可选共享都有代码。默认模组清单含 JEI，FTB Teams 需要在专门的可选组合中测试同队授权和退队。
- GT 扫描仪、研究站、遥测数据仓和不同算力档位已接入。通用航天科技树及按各任务解锁蓝图的规则属于后续设计。
- GCYR 月面新生成区块已接入真实坑形。独立 Ad Astra 和双后端同装仍在 [后端设计](22-provider-decoupling.md) 的规划范围内。早期 [载人原型 TODO](12-crewed-runtime-status.md#下一步-todo) 的画面、相机、多人压力与故障注入属于专项回归，需使用相应的当前运行组合重测。

## 基线验收与回归清单

审计时在该基线上完成离线 `devBundleStatus build`。28 件依赖清单通过，2076 条星历断言、157 条进度断言、176757 条 HV 飞行断言和 4 组电梯碰撞扫掠通过。Python 运行 40 项，39 项通过，符号链接用例因当前 Windows 环境跳过。

前次本地专服记录证明了正常的两次 C-20 货运、2 件上行、4 件下行以及无电着陆后重启恢复并供电卸载。前次客户端验收还覆盖背包与全局流体选择，以及两种 GUI 尺寸的 JEI 拖放。当前仓库可运行已有的独立飞行与 HV/月球验证工具，轨道加工闭环和故障用例现已纳入仓库的专服回归入口。客户端 JEI 拖放仍按手动步骤验收。

- [x] 固定运单预留后缺燃料，超时后停止发射并退回 2 件。恢复供给后原运单保持关闭，可以重新发单。主动撤销同样只退货一次。
- [x] 上行在靠泊时遇到满仓，接收端随后拆除。C-20 携 2 件货物返航，原发货端恢复库存，运单没有签收。
- [ ] 单独重测上行靠泊前后的重启与同址接收端重建。
- [x] 下行轨道提货成立时，工作流仍读到 `signed=false`。断电落地后保存并重启，同一飞船与运单保持关联。供电后只入库 4 件、回收 1 个返回舱，两个飞行任务各保留实物签收记录。
- [ ] 在客户端用实际红石线路验证已订阅的飞行事件。
- [x] 重型施工区注入障碍后停工，原址替换地面主控仍保留线路和建材。清除障碍后续建，普通和重型轨道终端均自动成型并启用。
- [x] S-50 第一趟签收 32 块。重启后其余三趟累计签收到 128 块，轨道终端完成施工，三艘返航飞船的回收事件在实体移除和账本重新加载后均能查询。
- [x] 装入 4100 条历史飞行和 4100 条旧 S-0 补给记录。历史飞行不占活跃任务容量，终态补给保留账目并压缩空货舱数据。
- [ ] 在客户端核对地面进度面板并实际乘坐重型车道。
- [x] 在无人在线的专服上核对远处信号端的短期区块加载、连接输入缺失的超时分支、方案槽位复用和 LuV 的实物研究数据门槛。
- [ ] 覆盖多玩家 S-0 角色、FTB 退队、跨维度信号端掉线、GUI 草稿保护。单独测量 C-20 准备 S-0 作业时同步加载轨道区块的耗时。[StationLogistics.java](../forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/station/StationLogistics.java#L93)
- [x] GT 装配机实际配方索引可分别查询遥测机壳、控制台和机柜，集成电路选择为 6、7、8。
- [x] 货运回归入口、初始化流程、日志标志和 JEI 手动验收步骤已放入仓库。

## 文档调整

- [README](../README.md) · [重型电梯](34-heavy-space-elevator-design.md#当前实现) 写清自动压力甲板、S-50 入口及手动轨道终端条件。
- [货运](42-freight-dispatch.md) · [工作流](43-telemetry-workflows.md) 写清补货暂停、固定运单、下行签收、所有者权限和草稿边界。
- [遥测等级与模型](../art/telemetry_center/README.md) 区分处理器制造研究及运行校验。
- [HV 首航](27-hv-first-flight.md) · [航天设计](24-space-program-and-industry.md) 明确历史阶段，链接现行玩法。[开发依赖](38-development-runtime-bundle.md) 更新 JEI 专服范围和最新客户端验收记录。[魔法推进](37-pollution-and-arcane-propulsion-plan.md#11-源码索引) 把旧的本机相邻仓库链接改为依赖源码路径与锁定清单。
