# 外星居民专用服压测

## 第 150 阶段的十五种困难

沿用下面的两次启动方法，测试名使用新的空目录，例如 `-PresidentTrial=Campus150`，两次都额外传入 `-PcampusDrill=true`。同时启用 `-PlunarDrill=true`。首程与重启必须用同一个目录。仅限专用测试世界，会创建固定坐标设施和测试人员。不要在同一构建目录同时运行另一套 Forge 任务。

1. 地球教学台由模拟玩家提供乱序工位和金线样品，亲手操作服务端容器。记录 `COURSE_TAUGHT`。教师查看无关箱子后继续，用 9 粒金示范压缩再拉丝。两条工线争用剩余 9 粒，撤销仓库登记人的管理权 75 刻，期间不得取走原料。归还权限后只允许一单先完成。补入事先备好的 9 粒，核对 `COURSE_SCARCITY`、`COURSE_DONE` 与 27 粒总账。
2. 月球仓起始 112 根铜线、255 个钢锭和 9 粒钢。供氧站缺电缺水，测试工具给应急箱放两块电池和两桶水，供氧工程师按原有互助权限处理。只有实际供氧恢复，月面才能开工。压缩机补齐 256 个钢锭。
3. 在轨道发电机已经向机器输出后关闭开关、耗尽缓存，移走 3 个铜锭，封闭直路，将电路 1 换成 2，先后使主办和持货者受伤。核对 `CAMPUS_BLACKOUT`、`LUNAR_FAILURE`、`LUNAR_HANDOVER` 和 `CAMPUS_HANDOVER_INJURY`。两次交接且 10 根现货到达后关闭航线，解除月球区块加载。必须看到 `LUNAR_UNLOADED` 和 `ALIEN_TRIAL_END` 后再保存并正常停服。
4. 重启后先检查月仓、发货口及库存，再归还原材料、恢复航线。由夹具模拟玩家把 LV 拉丝机换成已供电且电路正确的 MV 拉丝机，校验交接次数和课程记录。由原单续产、运输并返航。检查 `LUNAR_BALANCE` 与原订单 UUID 相同，月仓 128 根铜线和 256 个钢锭，轨道留 1 根，地球留 1 个泵。签收增量仍为 16 根，必须有一次且仅一次付费往返。若旅程超过一桶水的供氧时间，还应看到 `CAMPUS_RESUPPLY water=2000`。

在常规五档压测中，采样结束后才给每个居民记录两次手艺受挫和一次成功。用同一个世界重启，检查每个居民首次突破的时间和恢复次数，再追加挫折验证他是否会重新考虑。300 人档检查 `DECISION150_RELOAD breakthroughs=300`。这一步验证存档和判断变化，三次手艺经历由测试程序注入，不计作居民自主完成生产。

## 第 140 阶段的月球连续中断

使用全新且只监听回环地址的开发服实例。在 `forge` 下运行，按项目的整合环境准备依赖和服务器许可。不要指向玩家的世界。第二次在同一目录运行，仅把最后一项改成 `-PverifyResidents=true`。

```powershell
.\gradlew.bat --no-configuration-cache :runServer -I ../tools/server_fixtures/alien_load/forge.gradle -PdevThief=false -PdevShaders=false -PdevBundledMods=true -PresidentTrial=LunarRun -PresidentScale=100 -PresidentTicks=1180 -PresidentPlayers=true -PresidentPlayerCount=2 -PflightOnly=true -PlunarDrill=true -PplanetTrial=true -PcolonyTrial=true -PverifyResidents=false
```

1. 测试工具创建地球维修箱、轨道工厂、飞船航线、月球基地和队伍。地面留一个泵。轨道库存有 11 根铜线，保留 1 根。目标为月球入库 16 根。月球供氧站停机。
2. 系统生成外运订单后，工具移走 3 个铜锭，封住直路，清空拉丝机储能，让负责人受伤，电路从 1 改到 2。核对 `LUNAR_FAILURE` 和 `LUNAR_HANDOVER`。接班后才给月球应急箱放水和电池。必须经真实设备用水和恢复供氧，且 10 根现货到发货口，才能暂停航线。
3. 看到 `LUNAR_UNLOADED` 和 `ALIEN_TRIAL_END` 后执行 `save-all flush` 和 `stop`。等进程退出。第二次启动核对 `LUNAR_RESTART`。工具先还原铜锭，再通航，最后更换同型已充电、正确配置的拉丝机。上述干预由测试工具完成。工人无权拆机、拆墙或重写电路。
4. 核对 `LUNAR_BALANCE` 与初始订单编号、入库 16、余铜锭 0、当地留 1 线、地球留 1 泵、耗水 1,000 mB、供氧可用。必须有载货飞行、燃料消耗、签收、返航和仅一趟的 `LUNAR_COMPLETE`，且出现 `ALIEN_TRIAL_END`。出现异常、超时或缺少任一标志均为失败。正常保存并停止。

这个场景用真实世界刻和模拟队员，分开验证客户端界面、长期供需和高负载。带开发夹具的构建产物不可发布。

## 第 130 阶段的跨任务通行记忆

沿用第 110 阶段的五档采样和第 120 阶段的重启检查。保持 `decisionTrial=true`。性能采样结束后，测试工具为每个样本注入同一处的连续受阻经历。保存和正常停服，再用 `verifyResidents=true` 打开同一世界，查找 `DECISION130_RELOAD learnedRoads=300`。重启后换搬运任务复核原位置的额外代价，正上方三格不得误判。此项验证存档与楼层隔离，独立于居民实际行走和服务器耗时统计。

## 第 120 阶段的取料中断检查

沿用第 110 阶段参数，启用 `decisionTrial`，首次运行使用新实例。最后一轮采样完成后，再为每位在场居民模拟领取 6 块木板后道路中断，给中断记录设置 75 个游戏日的历史时间。保存、正常停服，以 `verifyResidents=true` 重开同一个世界。核对 `DECISION120_RELOAD revalidated=300`。要求原委托能查回领取人和数量，重数背包时不动有自定义名称的保留物品。这一组是存档注入测试，不计入居民自发完成的工作次数。

## 第 110 阶段的自动保存与复工检查

新建本地专用服实例。设置 `residentPlayerCount=100`、`residentPlayers=true`、`residentScale=300`、`residentTicks=1180`、`residentSoakSeconds=105`，使最大人群的采样覆盖第 6000 刻。核对 `CHECKPOINT110 phase=0 tier=4`，同时查看保存前 104 刻的慢刻、`ALIEN_SOAK_END` 以及 debug.log 中的 registryUs、dirtyUs、worldsUs、metadataUs、queued 和 committed。统计单位为微秒，后台用时与主线程用时分开。模拟观察者不产生真实网络流量。

采样结束后再给每位居民插入一份测试收据，把中断时间回拨 75 个游戏日。退出、重启同一个测试世界，检查 `DECISION110_RELOAD recounted=300`。空背包仍应为空，旧收据不能恢复物品。旧测试档没有这组测试数据。

## 第 100 阶段的长期任务检查

沿用下面的参数并使用新实例。最后一个采样窗口完成后，测试工具才给每个存活居民插入 1 个缺 7 个铁锭的中断任务和 7 个后续工作地点。重启后先给出来源不同的请求，再提供原请求。前者不得接单，后者只能从 SELECT 复查。核对 `DECISION100_RELOAD archived=300`。这些任务用来测试持久化，不计入自主劳动或性能采样。旧测试档没有此标记。

## 第 90 阶段的高负载与记忆复核

沿用下方跨任务协作命令。首次使用独立空白实例，`residentTrial` 取新名字。把模拟观察者数量改成 100，并在同一行追加以下选项。

```powershell
-PresidentScale=300 -PresidentSoakSeconds=600 -PbusyPlant=true -PcontractTrial=true
```

- 同时启用并行工厂时保留持续采样。八条产线在最后一档第 200 刻才启动，一次实际断电恢复与交货用了 1287 刻，单个 1180 刻窗口不够。复测时可设 `-PresidentSoakSeconds=105` 跑两个完整窗口，先确认 `PLANT_PARALLEL_OK`、`MIXED60_PLANT_OK` 和 `ALIEN_RESPONSE_OK`，再核对结束标记。
- 若货运状态显示 paused，先核对 `PLANET14_ROUTE` 的签收量和航次数。签收后等待施工时要一起看 `COLONY16_STATUS` 的电量和气压、居民可活动范围、`SETTLEMENT18_ARRIVAL_OK` 以及基地仓库余量。避免把签收后的停工误判成未发货。
- 依次记录 0、20、80、100、300 名活跃居民。每个窗口 1180 刻，最后一档按整窗计时，实际时长以 `ALIEN_SOAK_END` 为准。采样时不启动客户端。统计的是本机服务端刻时，模拟观察者没有握手、网络流量或渲染开销。
- 等待 `ALIEN_TRIAL_END`，在控制台执行 `save-all flush` 和 `stop`。保留同名实例及参数，追加 `-PverifyResidents=true` 重启。检查 `ALIEN_RELOADED active=300` 和 `DECISION90_RELOAD corrected=300`，再保存退出。首次启动之前的旧版压测存档没有复核标记。
- 压测结束后才给每位居民注入一条带坐标的测试专用受阻记录，避免混入正常决策和耗时。重启后验证记录只影响指定位置，实际核销后不再扣分。这个计数仅验证跨重启的读写与核销，实际绕路行为由独立的南、北仓库场景验证。

## 跨任务协作与重启

沿用下面的独立专用服配置。加入 `-PresidentPlayers=true -PresidentPlayerCount=8` 可在原有测区内布置 8 个模拟玩家，数量支持 1 到 100，默认 2。它们是 Forge FakePlayer，没有网络客户端。

```powershell
.\gradlew.bat --no-daemon --no-configuration-cache --max-workers=2 :runServer -I ../tools/server_fixtures/alien_load/forge.gradle -PdevThief=false -PdevShaders=false -PdevBundledMods=true -PresidentTrial=decision01 -PresidentTicks=1180 -PresponseDrill=true -PdecisionTrial=true -PplanetTrial=true -PexpansionTrial=true -PcolonyTrial=true -PgrowthTrial=true -PsettlementTrial=true -PresidentPlayers=true -PresidentPlayerCount=8
```

检查 `DECISION20_AID_OK`、`RESPONSE_OK`、`ALIEN_RESPONSE_OK`、四档 `ALIEN_TRIAL count` 和 `ALIEN_TRIAL_END`。输入 `save-all flush`，再用 `stop` 正常退出。同一命令增加 `-PverifyResidents=true` 从同一世界启动，检查 `DECISION20_RELOAD_OK`、`PLANET14_RELOAD_OK`、`ALIEN_RELOADED`。主办背包应为空，交付箱是 8，月球居民仍有 3。检查后照常保存停服。

## 百人混合负载和市场账目

在上面的跨任务测试命令上追加以下参数，换用新的测试实例名。

```text
-PresidentScale=100 -PresidentSoakSeconds=165 -PbusyPlant=true -PcontractTrial=true
```

- 采样档位为 0、20、80、100 名居民。另有 8 个模拟玩家。最后一档还会临时加入 8 名受雇工人，运行八台有实际输入、供电和输出的格雷洗矿机。测试中重读工单并恢复夹具提供的供电，等待 `PLANT_PARALLEL_OK` 和 `MIXED60_PLANT_OK`。工人和设备只在该轮存在。首轮完成前不要停服。
- 如果修改采样窗口长度，确保最后一档覆盖至少 2,400 刻，留给上料及恢复。结束检查 `ALIEN_SOAK_END`、`ALIEN_TRIAL_END`。保存停服后追加 `-PverifyResidents=true` 重启，检查存档身份、个人钱包、关系、工单和货运签收。
- 可选长测另加 `-PmarketWeek=true`，需要同时打开正数的 `residentSoakSeconds`。在单独区域布置 4 名搬运员和 4 名月球居民，开局合计 64 面包、48 小麦、48 绿宝石，不指定成交和关系。每隔 24,000 个服务器刻核对吃掉的、烤出的和买卖双方的账目，直至 7 轮全部通过。20 TPS 约需 140 分钟。本地昼夜加速时以日志的 `daylight` 字段为准。手动提前停止只能报告实际完成轮数，不算通过七轮。
- 主测试人群的 `ALIEN_MARKET_TRIALS` 统计观察、碰面、供需和未成交原因。独立市场的 `MARKET57_DAY` 与它分开记账。两边不要合并计算成交率。

## 城市实测

- 在下方专用服命令上加 `-PcityTrial=true`。单独选一个新的测试世界，不要和人群压测共用同一存档。保留相同参数，再带 `-PverifyResidents=true` 重启同一世界。夹具使用实际 GTCEu 和货运口，需要启用测试整合包。
- 城市开工时仓库只够铺平台，验证无料不会空建，补料后检查房屋、工业区、市场、障碍物和第一台压缩机。向营地加入八位已登记互助的月球居民，再查扩建、第二条线、太空港、市贸缺口、每个方块和仓库结余。要求首轮出现 `CITY19_SHORT_OK`、`CITY19_GROWTH_OK`、`CITY19_MARKET_OK`、`CITY19_BUILD_OK`，第二轮出现 `CITY19_RELOAD_OK`。
- 另用原人群压测及开拓参数跑真实联运。测试夹具在基线阶段异步预热实验场地，启动抢险后第 50 刻移除临时区块票。慢刻日志 `TICK19_SLOW` 分别列游戏和夹具时间，`TICK19_SAMPLE` 为抽样堆栈。两者都只出现在测试服。

只在一次性的 Forge 开发服上运行。脚本会修改时间和刷怪规则、强制加载一片区块、布置据点并加入带有固定 UUID 的真实居民实体。它不会检查或备份已有玩家存档。不要用生产世界。

从 `forge` 目录运行。每轮用全新的 `build/resident-trials/<编号>` 目录，准备已接受许可的测试服配置。测试采用原版平坦世界，草方块在 Y=-61，固定种子 532593，关结构生成，模拟和视距各 4，服务器仅监听本机。不要把这份关结构生成的配置用于自然建筑 GameTest。

```powershell
.\gradlew.bat --no-daemon --no-configuration-cache --max-workers=2 :runServer -I ../tools/server_fixtures/alien_load/forge.gradle -PresidentTrial=sample01 -PdevThief=false -PdevShaders=false -PdevBundledMods=true
```

- 只在显式指定该初始化脚本时编译测量代码。每档先预热 100 刻，默认正式记录 400 刻，可加 `-PresidentTicks=800`。加 `-PresidentPlayers=true` 会加入两个服务器端模拟玩家，不产生实际网络连接。
- 每组 20 人，10 种居民，固定据点、面包桶和活动范围。每 80 刻投放绿宝石并让一名居民受伤。不开无 AI，不改生物移动速度。采样从服务端 START 到 END 事件，不计等待下一刻的休眠。TPS 单独使用墙钟测量。检查每个实体实际经历的刻数。记录 50 毫秒以上的刻数、每秒抽样的行走人数总和、导航实际切换到新路径的次数、采样结束时 JVM 已用堆。路经计数不含未采用的寻路尝试，已用堆包括其他模组和待回收对象。
- 看到 `ALIEN_TRIAL_END` 后用控制台执行 `save-all flush` 和 `stop`。使用同一目录和命令追加 `-PverifyResidents=true` 重启，不会再次生成人群。检查 `ALIEN_RELOADED`、确认保存的居民重新活动并保有个人记录，再正常停服。
- 可加 `-PresponseDrill=true -PresidentPlayers=true -PresidentTicks=900`，在空服基线之后同时布置三段铜箔线、两台拉丝机、独立联产区、一个故障供氧站和一座独立避难基地。需要 Forge、Bandfolk、Immersive Astra 和 GTCEu。仅限全新测试世界，强制加载及布置演练区可能造成一次性停顿。先核对 `CASCADE_OK` 的三批实产、改道两次、人员交接、带料重载和余料回库，再核对 `RESPONSE_OK` 中的电量、16 根铜线、一次外星协产、补液、救援、步行撤离和气压，以及 `ALIEN_RESPONSE_OK` 的模拟玩家数。仅出现 `ALIEN_TRIAL_END` 或构建成功不足以确认事故处理通过。重复加载验证不再生成演练场地。
- 同一轮还须出现 `INDUSTRY_ALLOY_OK`、`INDUSTRY_WASH_OK`、`INDUSTRY_MULTI_OK` 和 `INDUSTRY_COOLANT_OK`。依次核对两步合金合成和换机、洗矿概率实收和空桶、独占总线交货、哈氏合金冷冻前后的两个流体仓。输入原料、模拟电网和断电由测试场提供。加工、抽取、产率与实际耗电交给格雷。测试场适配本仓库整合包的物品和配方，调整魔改配方后可能需要更新样品与断言。
- 多线演练须出现 `FACTORY12_LINES_OK` 和 `FACTORY12_SHARED_OK`。前者验证四道工序加工青铜箔、提取水并行运行，订单序列化回读，250 mB 底量和 1000 mB 净增量，余料、空桶与货袋对账。后者要求两座成型冷冻机共用输入总线、每座有两个输出口，未经授权拒绝执行，授权后分批交付，月球居民实际交出唯一的热红钢锭，最后解除互锁。两者都通过才会记录 `ALIEN_RESPONSE_OK`。
- 加入工厂托管演练后建议每档至少 `-PresidentTicks=1180`。检查 `FACTORY13_CONTROL_OK`、`FACTORY13_RESTOCK_OK`、`FACTORY13_CHEM_OK`、`FACTORY13_FREIGHT_OK` 和 `ALIEN_RESPONSE_OK`。维护仓设在检查前 10 个工作刻，预算只够一轮。实物核对包括补货两轮、装罐、退回空桶和月球库存。货运测试故意留空发射位，断言备货后没有假签收或再次发货。需要另测真实飞船的全航程。
- 验证开拓时，在发展规划参数上加 `-PsettlementTrial=true`，首次与重启参数保持一致。取代直接在月面生成第三名居民的做法，改由地球轨道留守 1 人，另一人随真实运单迁往月面。综合测试月面先有 2 名居民，抢修另登记 2 名工程师，开工门槛设为 5。完整压测检查 `SETTLEMENT18_ARRIVAL_OK`、`SETTLEMENT18_REDIRECT_OK`、`SETTLEMENT18_DISASTER_OK` 和 `SETTLEMENT18_TOWN_OK`。独立工区仅有一名农夫，授权煤矿点 1 块，矿机桶补 2 份煤；两个候选址选远处矿点，施工中在仓库附近加入熔岩并核对停工，再清除危险。实物验收 51 块双院建筑和独立 LV 压缩线。二次启动检查 `SETTLEMENT18_TOWN_RELOAD_OK` 和 `SETTLEMENT18_RELOAD_OK`。另用新目录加 `-PflightOnly=true` 让月球基地从无人状态起步，轨道 3 人留 1 人并搭载 2 人，第一次出航时保存退出。重启核对 `SETTLEMENT18_PIONEERS_OK`、1 趟运输、10 块签收、9 块平台、原 UUID 到达且源端没有重复实体。测试夹具生成材料、试验地、模拟玩家及初始队伍，发行版不含这些代码。
- 验证发展规划时，在下方多星球殖民地、扩建和联运压测参数上再加 `-PgrowthTrial=true`，首次和重启须一致。轨道扩产原阈值降到 1，实际可用库存为 10，人均储备 12，按在场人数计算预测线。月球先到 2 人，配船并改线后第 3 人才进场。供氧事故第一次补给用 8,000 EU 电池，电池剩余量不足额定单次输出时应继续放电，然后领用下一块电池。另有主世界独立矿区从 1 人增加到 2 人，提取 3 份煤后撤掉加载票，等待真实卸载至少 720 刻。重新加载核实实物后再取走 1 份煤。检查 `GROWTH17_CENSUS_OK`、`GROWTH17_EXPANSION_OK`、`GROWTH17_ROUTE_OK`、`GROWTH17_UNLOAD_OK`、`GROWTH17_RECONCILE_OK`、`GROWTH17_MINE_OK`、`GROWTH17_CELL_OK` 和重启后的 `GROWTH17_BOUNDS_OK`、 `GROWTH17_RELOAD_OK`。单独航行中断参数在这一模式下只验证联运和扩产，不加载独立矿区。
- 验证多星球殖民地时，在下方联运和扩建参数基础上，两次启动都加 `-PcolonyTrial=true`。轨道仓库初始无铁锭，独立采收桶提供 9 锭，施工后的压缩机从零电量开始，互助居民从应急箱取电池。主世界另一条线只有 8 份煤，等待压缩订单唤醒矿工，核对相邻未授权矿石、铁镐磨损和成品。月面供氧机断电缺水，先空箱等候，再补入电池和水桶。必须看到 `COLONY16_POWER_OK`、`COLONY16_MINE_OK`、`COLONY16_OUTAGE_OK`、`COLONY16_AIR_OK` 及下方联运和重载结果。
- 单独复测飞行中断时，用全新目录，两次启动都加 `-PflightOnly=true -PexpansionTrial=true -PcolonyTrial=true -PresidentPlayers=true`。首轮等到 `COLONY16_SAVE_IN_FLIGHT` 和 `ALIEN_TRIAL_END` 后执行 `save-all flush` 和 `stop`。第二次追加 `-PverifyResidents=true`，检查 `COLONY16_RESTART_OK` 的签收、航次、燃料、月面施工和仓库余量。这组不运行主世界矿区、供氧事故和分档压测。
- 验证自主扩建时，在下方联运参数基础上，首轮和重启都加 `-PexpansionTrial=true`。首轮同时检验两个授权厂址、延迟提供双股锡线、真实 LV 压缩机施工及接单、两人到岗自动选月面工地、主发货口装货前封闭、备用口接手。测试设施提供初始物资、机器电量和重力装置供电。月球居民参与调度和公共卸货，受雇伙计施工。受阻退料后，脚本暂停施工伙计的实体更新，检查没有提前派工或扣料，再恢复更新核对最后一格。必须看到 `COLONY15_SHORTAGE_OK`、`COLONY15_EXPANSION_OK`、`COLONY15_SETTLE_OK`、`COLONY15_SWITCH_OK`、`COLONY15_RESUME_OK`、`PLANET14_BASE_OK` 和 `PLANET14_FLIGHT_OK`，重启先独立核对登记，再模拟回访并检查压缩机实体，应看到 `COLONY15_MACHINE_OK`、`PLANET14_CLAIM_OK` 和 `PLANET14_RELOAD_OK`。若只复现航次，可在新世界首轮加 `-PflightOnly=true`，不用于居民分档或重启测试。
- 验证跨星球联运时，在同一条压测命令及重启命令追加 `-PresponseDrill=true -PplanetTrial=true -PresidentPlayers=true -PresidentTicks=1180`。首次启动会额外布置地球轨道模板站、已登记的货船、满电压缩机、供电中的重力装置、月面收货点和测试队伍。仅测试脚本会准备这些资源、保持试验区块加载并模拟玩家清理障碍。货船建造过程不在测试范围内。
- 首轮检查 `PLANET14_DEBIT`、`PLANET14_BASE_OK`、`PLANET14_FLIGHT_OK`。先消耗 9 锭，保留源仓 1 块及发货口 1 块。货船实际签收 10 块，月球居民入库 9 块，施工遇到黑曜石退料，障碍清除后平台完成，收货口余 1 块。返航后应进入 stocked，不能重复开工。重启确认 `PLANET14_RELOAD_OK` 与一趟货运记录。普通 `-PflightOnly=true` 首轮仅限新测试目录，第十六阶段航行重启按上方单独参数操作。
- 压测完毕后去掉 `-I` 和压测参数再构建发行包，检查包里没有 `audit/AlienLoad`。两次对照需使用相同配置、人数、堆大小和模组。

### 第 140 阶段复测

在新试验目录使用 100 名模拟观察者和 300 名居民。保留事故演练、生产、殖民地和决策回归参数，设置 `-PresidentTicks=1180 -PresidentScale=300 -PresidentPlayers=true -PresidentPlayerCount=100 -PresidentSoakSeconds=390`。到达 `ALIEN_TRIAL_END` 后执行 `save-all flush` 和 `stop`。保留首次的 debug.log，再用相同目录和 `-PverifyResidents=true` 重开。

- 负载按 0、20、80、100、300 名居民递增。观察者没有独立网络连接。每个 300 人窗口有 1,180 个采样刻。用 `CHECKPOINT110 phase=0 tier=4` 对齐每次自然保存的 `Bandfolk checkpoint files`、`Bandfolk autosave` 和 `Bandfolk committed level.dat`。记录整刻、序列化、复制、世界保存与后台 I/O 的耗时，异步时间和主线程时间不能相加。
- 采样后为每个居民准备两次同类故障及恢复证据。重启改用不同地点的同类任务，确认能够提前考虑第二处故障，抵达后又能撤销错误推测。要求看到 `DECISION130_RELOAD learnedRoads=300` 和 `DECISION140_RELOAD patterns=300`，并复核跨星球签收和撤权测试。

### 多组并发洗矿和长测

在上述隔离的试验服上附加 `-PbusyPlant=true -PplantLanes=16 -PrepeatPlant=true -PresidentSoakSeconds=1810`。
`plantLanes` 可选 8、16、24、32，每 8 条用独立队伍、库存和供电，分散搭台，允许同时加工。
默认只运行一次。开启重复后以 3600 刻为间隔，按目标秒数每 180 秒安排一轮，最多 120 轮。
每轮重新签发真实洗矿订单、断电、读回工单、恢复供电、核对水桶与交货，再释放场地。
核对 `ALIEN_PLANT_OK` 的 delivered 和 round，以及 `ALIEN_SOAK_END`、重启前后的账目。
这里测试的是多组工厂共服负荷，试验台搭建、拆除和等待期间并非全部机器始终运行。
