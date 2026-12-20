# Bandfolk 试验版服务端验证记录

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
