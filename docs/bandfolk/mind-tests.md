# Bandfolk 试验版服务端验证记录

## 第四阶段 · [从经历中学习](learning.md)

基于 `2b2e2968`。Forge 47.4.29，Minecraft 1.20.1，Java 17。使用临时入口调用正式源码中的 GameTest，组间有交叉。

- 单模组回归在第三阶段基础上增加 `LearningTests` 四项。第一轮发现通路恢复后，换起点的搬运人虽然成功交货，主办仍保留旧的封路判断。已改成根据实际送达重新评估，不把另一条路径的耗时当成原路耗时。
- 对照包含同一人运过绿宝石后与近一格的新人竞争金锭任务、仓库被封后调整后续查仓及通路恢复、竹子制木棍成功又因材料变化失败后改用木板，还检查了相同工种的不同耗时、不同工种不混分、任务记录上限、衰减和雇主隔离。
- GTCEu 与 Immersive Astra 联动组 18/18。包含前述四项和第三阶段十四项。验证格雷补料、维护和交付，测试夹具带两名乘员进行地月转移。没有测试真人驾驶、对接或多人高负载。
- [保存并重启](../../tools/server_fixtures/bandfolk_orders/README.md)前后各 2/2。对比路线记录、搬运人和订单编号，交付箱收到 16 个绿宝石，来源箱余 1 个。主办收到搬运实绩。另一个格雷订单交付 16 根铜线，实际加工 1 批。
- 复测中，陌生布局的底层通道一度穿过山体。日志显示两名测试居民在起点窒息。现在测试场地在放障碍物前先清理地板上方四格，保留原来的锁、墙、货物数量和交付断言。

单模组最终回归 47/47。使用同一批伙计做两轮配送，第二轮保留记忆，随后在另一组布局中独立核验。统计的是现有跑腿与新增经验共同运行的结果，未单独隔离每个评分项的贡献。

| 组别 | 完成 | 累计游戏刻 | 失败动作 | 重复失败 | 玩家干预 | 平均每次决策 |
| --- | --- | --- | --- | --- | --- | --- |
| 121603 第一轮 | 12/12 | 1169 | 10 | 0 | 0 | 49.6 微秒 |
| 121603 原班重做 | 12/12 | 1217 | 0 | 0 | 0 | 33.5 微秒 |
| 9473161 陌生布局 | 12/12 | 1108 | 8 | 0 | 0 | 38.6 微秒 |

失败动作包含遇到空仓、锁和障碍后的改道等情况。总用时为每条任务从开始到结束的游戏刻之和。第二轮少了 10 次失败动作，累计用时多 48 刻，不能由此推断任务整体提速。决策耗时在 GameTest 服务器中按纳秒累计后除以决策次数。

**专用服与客户端复核**　专用服单独运行封路后恢复、配方失败切换两个场景，保存后两个测试信标均为绿色。正式包在独立整合包存档中使用原有三名受雇伙计。每次对照前由夹具重置协作箱，主办、工作场地、订单指令相同，未改记忆数据。

第一次缺 1 根木棍，给 2 块橡木板和 2 根竹子，阿川用木板做出 4 根，交 1 根，余 3 根。将协作箱重设为仅有 4 根竹子，再补 2 根木棍。最后恢复两种材料各 2 个、缺口 1 根，阿川这次选了竹子，交付箱从 3 根增到 4 根，2 块木板未动。随后补煤炭，伙计把火把从 8 支补到 16 支。主办的 `/ia crew 心声` 显示阿南的搬运和制作记录。

## 第三阶段 · [分工与多级生产](workshop.md)

基于 `3fa70c72`。Minecraft 1.20.1、Forge 47.4.29、Java 17。下表的测试组有重叠。使用独立存档和临时 GameTest 入口，入口不随正式包发布。

| 环境 | 实际核验 |
| --- | --- |
| 文明单模组，严格模式 | 43/43。第二阶段的 35 项加 `WorkshopTests` 的 8 项。包含分仓领料、漏斗多级制作、火把配方、工作台移除与恢复、携货待命、未领取改派、外部补齐、熔炼途中取走原料、箱满和撤权 |
| 格雷与航天联动 | 14/14。GTCEu 7.5.3 与 Immersive Astra 1.0.0。包含火把多配方、拉丝机协作、停线维修、地月组合订单、缓冲箱、封路、蓝图、复制、技术线、后备箱和剪线钳。航班环节沿用测试夹具 |
| 三人漏斗单 | 取 2 个原木、5 个铁锭，各保留 1 个。验证两人同时领取、每人只占一项、每个来源只去一人、中间件由同伴接手，四次合成后交付一个漏斗。途中序列化再恢复 |
| 格雷铜线单 | 交付箱已有 4 根、现货 6 根。补料时 3 份粗铜和 1 个煤炭经普通熔炉供给拉丝机。核对 3 批加工、维修耗 1 份胶带、交齐 16 根及预留 2 锭铜。专用服也复测了携货待命与拉丝机协作 |
| 保存关服再开服 | [重启夹具](../../tools/server_fixtures/bandfolk_orders/README.md)确认订单和协办 UUID 相同，来源余 1 个绿宝石、交付 16 个。原格雷订单也恢复，待收 0，交付 16 根铜线，工具 1 件 |

中间一轮中，原有的 `villagerTreatsTheWorstInjuryInItsOwnVillage` 失败一次。未改救治代码或断言，后面 42 项和 43 项两轮都通过。原因未定位。没有用这组测试证明大规模玩家并发、服务器崩溃强杀或任意模组配方的行为。

**客户端实测**　独立测试存档用调试夹具布置四个木桶、工作台和三名受雇伙计。用玩家的 `/ia crew` 指令设置保留量、下单和查看进度。第一次发现火把误报缺黏性树脂。给候选配方增加库存优先排序后，专用服通过火把测试。客户端重开原测试档核对同一订单 UUID，无需重发、补料。并行两份取料任务，阿南运回 1 个原木，阿北运回 2 个煤炭并制作木棍，阿川完成火把。共合成 4 次，交付箱有 8 支火把，两个来源各余 1 件，协作箱余 2 块木板和 2 根木棍。再下相同目标，零搬运、零制作，四个桶的库存不变。

## 第二阶段 · 保留原单并改换方案

在 `a27f859b` 上使用独立测试世界，Forge 47.4.29、Java 17。两组测试均为临时入口调用仓库内的 GameTest 方法。下面的组别有交叉，不合并成互不重复的项目数。

| 运行 | 核验结果 |
| --- | --- |
| 文明单模组，默认严格模式 | 35/35。覆盖下方第一阶段的 30 项和本次新增的 5 项 |
| 格雷与航天联动 | 12/12。GTCEu 7.5.3 与 Immersive Astra 1.0.0。覆盖生产、维护仓、缓冲箱、备用来源、封路、月面交货、蓝图施工、复制、技术线、补件与剪线钳改道 |
| 关服后重开同一测试世界 | 两名伙计的 UUID 保持一致。关服时待交 2、工具 1、原料 3，重开后待交 0、工具 1、原料 3，交付铜线 16，恢复批次计数 1 |
| 独立无界面服 | 使用 `:runServer`，对被封仓库改道和平台补料各执行一个用例。保存后检查两处测试信标均为黄绿色玻璃，正常停服 |
| 客户端单人测试副本 | 用调试工具布置 MV 拉丝线，建材箱故意少 1 个漏斗。开工后补进后备箱，伙计自行完成 4/4、接电、还钳。漏斗投入 1 个铜锭，输出桶收 2 根铜线 |

独立服加载 GTCEu 时，测试名称经整合包转换为下划线形式。在有测试命令的独立空白世界中使用 `test run skip_sealed_store_and_respect_other_reserves` 和 `test run platform_resumes_from_second_store_once`。测试会布置场地，不要在玩家存档执行。专用服日志仍有 Rhino 扫描客户端类的报错，未阻止以上用例运行。

新增用例可在 `HandGatherTests` 查阅 `craftPickOnlyAfterRestockAndKeepLastIron`、`shelvedOreKeepsOnlyItsOwnProgress`、`platformResumesFromSecondStoreOnce`、`noBenchNoCraftAndRevocationStopsUse`，以及 `CrewOrderTests.skipSealedStoreAndRespectOtherReserves`。联动新增 `CrewOrderTests.backupFactory`、`LineConstructionTests.restock` 和 `LineConstructionTests.cutterDetour`。

送货专项里，固定布局第一轮与重放各完成 12/12，陌生布局完成 12/12。三轮重复失败和玩家干预均为 0。固定布局首次有 10 次可恢复失败，重放为 0，但耗时从 1169 刻变为 1217 刻。这组记录只说明少走了失败分支，不能据此断言更快。

复测重启必须用隔离世界。在 `forge` 目录运行下面的命令两次，每对测试换一个新的 `crewRestart` 名字。检查日志里的 `ORDER_STOP`、`ORDER_RESTART_OK` 和一致的人员编号。

```powershell
.\gradlew.bat --no-daemon --no-configuration-cache :runGameTestServer -PdevThief=false -PdevShaders=false -PdevBundledMods=true -PcrewRestart=MyNewPair01 --init-script ../tools/server_fixtures/bandfolk_orders/forge.gradle
```

## 第一阶段历史对照

所有测试使用独立世界，不涉及玩家存档。基准为 `aa67ff95`。对照重跑只覆盖旧自治全套失败的 16 项。完整结果及边界见[设计稿](mind.md)。

## 默认严格模式

三轮逐步扩大测试范围，分别为 19、29、30 项。下面列出最后一轮，重复用例不重复计数。采用隔离的 Forge GameTest 批次，临时入口直接调用工程测试方法，不进入发布包。

| 测试类 | 方法 | 最后一轮 |
| --- | --- | --- |
| HandMindTests | `onlyTheVictimFightsBack` | 通过 |
| HandMindTests | `treatmentMakesMemories` | 通过 |
| HandMindTests | `sameJobDifferentChoices` | 通过 |
| ErrandGameTests | `guardDeliversWithoutRetraining` | 通过 |
| ErrandGameTests | `walksToRememberedGrainAndFindsAlternative` | 通过 |
| ErrandGameTests | `lockedBoxDelegatedOnlyToHolder` | 通过 |
| ErrandGameTests | `fullDestinationAndCargoReload` | 通过 |
| ErrandGameTests | `fireDropsOnceAndRevocationCancels` | 通过 |
| ErrandGameTests | `sourceEmptiedBetweenCheckAndTake` | 通过 |
| ErrandGameTests | `pausesForMealAndResumesSameOrder` | 通过 |
| ErrandGameTests | `blockedRouteReopensAndWitnessCanBeWrong` | 通过 |
| HandRecoveryTests | `villagerTreatsTheWorstInjuryInItsOwnVillage` | 通过 |
| HandGatherTests | `mineRequiresTierAndSurvivesInterruptions` | 通过 |
| HandGatherTests | `fellNaturalStemAndWaitForSpace` | 通过 |
| HandGatherTests | `cancelReturnsBorrowedGear` | 通过 |
| HandGatherTests | `minerWalksBackWithSilkTouch` | 通过 |
| HandGatherTests | `replacedOreIsNotMined` | 通过 |
| HandGatherTests | `protectedOreWaitsThenResumes` | 通过 |
| BandLedgerTests | `handbookCraftsAndLinksEveryChapter` | 通过 |
| ErrandGameTests | `learnsOnlyFromVisibleAuthorizedRestocking` | 通过 |
| CrewOrderTests | `wallAndReload` | 通过 |
| ErrandGameTests | `unseenDeliveryLayouts` | 通过 |
| ErrandGameTests | `seededDeliveryReplay` | 通过 |
| ErrandGameTests | `noSupplyStopsWithReason` | 通过 |
| ErrandGameTests | `duskStopsUnsatisfiedOrders` | 通过 |
| ErrandGameTests | `idleHaulerReturnsHomeAtNight` | 通过 |
| HandRecoveryTests | `onlyOneCrewHandApproachesAndTreatsTheSamePatient` | 通过 |
| HandTerrainTests | `terrainProjectsWorkWithRealBlocksAndStock` | 通过 |
| HandTerrainTests | `blockedColumnsWaitWhileOtherWorkContinues` | 通过 |
| ErrandGameTests | `authorizedReportDoesNotChangeOrder` | 通过 |

## 启用旧自治后的全量与单独重跑

| 测试类 | 方法 | 试验版全套 | 原工程单独 | 试验版单独 |
| --- | --- | --- | --- | --- |
| HandConductTests | `handsOpenWoodenDoorsWhilePursuingZombies` | 失败 | 失败 | 失败 |
| HandConductTests | `awakeResidentAndWaitingGuardInterceptAThiefAtNight` | 失败 | 失败 | 失败 |
| HandConductTests | `villagersEquipOutsideVillagesAndOnlyUnhiredCiviliansRetreat` | 失败 | 失败 | 失败 |
| HandCoverTests | `handNoticesThievesOnlyCloseAndInItsFieldOfView` | 失败 | 失败 | 失败 |
| HandCoverTests | `guardApproachesAReachableSupportBelowAHighEnemy` | 失败 | 失败 | 失败 |
| HandCoverTests | `armedGuardDigsReachableFootingBeforeShooting` | 失败 | 通过 | 通过 |
| HandCoverTests | `armedGuardShootsWhenTheFootingIsBlocked` | 失败 | 失败 | 失败 |
| HandFollowTests | `recallStaffUsesAClearSubmergedLanding` | 失败 | 通过 | 通过 |
| HandFollowTests | `followsQuicklyAndCatchesUpOnlyOnSafeGround` | 失败 | 失败 | 失败 |
| HandGuardTests | `onlyGuardMarkedContainers` | 失败 | 失败 | 失败 |
| HandRecoveryTests | `hiredAndUnhiredHandsRecoverSlowlyWithoutUsableSupplies` | 失败 | 失败 | 失败 |
| HandRecoveryTests | `unarmedHandsEquipWeaponsAndArmorFromChests` | 失败 | 失败 | 失败 |
| HandWorkshopTests | `learnsWhichNorthernStoreIsReachable` | 失败 | 失败 | 失败 |
| HandWorkshopTests | `learnsWhichSouthernStoreIsReachable` | 失败 | 失败 | 失败 |
| VillageOutpostTests | `villagersKeepTheirTradeAndShareMealsAtTheMeetingPlace` | 失败 | 失败 | 失败 |
| VillageOutpostTests | `villageRightsProtectionAndVengeance` | 失败 | 失败 | 失败 |

两组对照使用相同的用例、世界模板和超时，分别建立新测试世界。受生物生成、时间与路径影响，同一场景的结果仍可能变化。这里比较的是用例是否通过，未证明每项失败的具体成因相同。
