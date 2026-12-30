# 站际对接与发射回归

站际对接与发射使用本地 Forge 1.20.1 独立服。活动飞船另有 NeoForge 1.21.1 入口。正常构建不引入测试类。测试会放置方块、移除舱壁、创建飞行器并自动停服，请为两组测试各准备一个全新的开发服目录，按 Minecraft EULA 及项目开发服要求配置。不要使用已有玩家世界。建议在 server.properties 中设置 `server-ip=127.0.0.1`、`server-port=0`、`online-mode=true`、`level-type=minecraft:flat`、`spawn-protection=0` 和 `max-tick-time=180000`。

在仓库的 forge 目录下依次运行下列 PowerShell 命令。前两组用不同目录，最后一条复用第二组的存档。每次执行后先看日志。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$flight = Join-Path $env:TEMP ia-docking-test
$launch = Join-Path $env:TEMP ia-launch-test
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$flight" "-Dastra.audit.mode=flight" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$launch" "-Dastra.audit.mode=hv" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$launch" "-Dastra.audit.mode=hvresume" :runServer
```

- `flight` 应出现 `DOCK_AUDIT COMPLETE failures=0`，且不得出现 `DOCK_AUDIT EXCEPTION`。使用两个服务端模拟玩家。穿梭艇逐刻调用飞行校验。C20 直接从轨道进近开始。另核对 P1 舱门退出、P3 船长离船撤权与油船旧快照重放，已签收批次不得重复退款。
- `hv` 应出现三行 `DOCK_LAUNCH PASS`，并在 `CHECKPOINT P01_FLIGHT` 保存后退出。
- `hvresume` 从上一步存档继续，检查最后的 `DOCK_HV` 状态及 `ASTRA_HV_VERIFY` 记录。Gradle 自身成功退出只表示服务器正常关闭。
- 正式出包时不要传入本目录的初始化脚本。可用 `jar tf` 检查产物不含 `audit/`。

参见[场景与结果](../../../docs/station-docking-safety.md)。

## 主带打捞测试

使用一个全新的、已按上文配置的本地测试目录。先在 Forge 目录运行第一条命令，出现 `BELT_HULL CHECKPOINT` 且进程正常结束后，在相同目录和存档上运行第二条。不要用玩家的存档。NeoForge 版见 [Neo 夹具](neo/README.md)。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$belt = Join-Path $env:TEMP ia-belt-test
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$belt" "-Dastra.audit.mode=beltSuite" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$belt" "-Dastra.audit.mode=beltResume" :runServer
```

查两次日志，确认没有 `BELT_* FAIL`，同时有 `BELT_STRESS PASS`、`BELT_HULL RESTORED` 和各自的 `BELT_AUDIT COMPLETE`。重启阶段会有意构造两条冲突清单，检查能否安全隔离。夹具里的 400 次往返包含放置、权限回调、真实存盘和库存对账。运动采样在预加载空域内单独调用实体更新，先预热 48 次，再计时 320 批。另记录 368 步的原版位置包编码字节数，不含包头、TCP、压缩、接收者倍数、乘员或其他模组的流量。移动耗时不含包编码和整个世界的 tick。

正常打包不要指定测试 init 脚本。确认构建产物不含 audit 包、SalvageAudit 或 SalvageStress。

## 天然碎片牵引

在独立的 Forge 测试目录运行 `beltNatural`，再复用同一存档运行 `beltNaturalResume`。NeoForge 的隔离夹具使用 `-Mode beltNaturalBoth`。首轮检查天然碎片的切离、扫掠碰撞、自转、双件分裂、牵引和停泊，并验证改造过的遗迹托架拒绝切离、完好的托架可以搬运。重启后检查两件碎片和唯一清单，并在独立的岩体编辑对象中模拟来源缺口还未写盘时的恢复。比对两轮日志中的 `NATURAL_FRAGMENT CHECKPOINT` 和 `NATURAL_FRAGMENT RESTORED`。

## 活动船体与运行中的机器

服务端模式 `vesselMotion` 增加隔窗货权、双箱独占、遮挡和移出范围断开测试。检查 `VESSEL WINDOW PASS`。模式 `vesselDock` 在靠港测试后临时切到自由飞行，验证倾斜姿态下穿门往返的位置、视线和速度。检查 `DOCK_PASSAGE PASS free roll`。两版的客户端画面与真实菜单另用[船舱客户端实测](client/README.md)检查。

Forge 从上面的 `$init` 继续，准备两个新测试目录。第一组跑两次，第二次读取第一次保存的焦炉配方。碰撞测试另用全新世界。

```powershell
$machines = Join-Path $env:TEMP ia-live-machines
$motion = Join-Path $env:TEMP ia-vessel-motion
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$machines" "-Dastra.audit.mode=vessel" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$machines" "-Dastra.audit.mode=vesselResume" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$motion" "-Dastra.audit.mode=vesselMotion" :runServer
```

NeoForge 从仓库根目录使用 `tools/server_fixtures/docking/neo/run.ps1`，沿用主带测试的工作目录、模组包和开发服配置。分别用新的 `-Run` 名称运行 `-Mode vesselBoth` 和 `-Mode vesselMotion`。脚本会在测试副本中注入夹具。两个平台的正式打包都不能包含测试类。

每次均须正常退出，日志应含 `VESSEL_AUDIT COMPLETE` 且无 `VESSEL_AUDIT FAIL`。对照 `VESSEL MOTION` 的位置和两种 GT 机器进度，并检查 `VESSEL CHECKPOINT`、`VESSEL RESTORED`。运动测试的 `VESSEL_MOTION BENCH` 只测空域内单船求解。双人测试使用服务器模拟玩家，检查舱外投影、库存守恒、访问和船内改建，还要在退出前看到 `VESSEL CREW PASS retired interior unloaded`。客户端图像和网络延迟需要另外测试。

另在新的专服测试目录运行 Forge `-Dastra.audit.mode=vesselProcessing` 或 NeoForge `-Mode vesselProcessing`。该场景复用真实接驳站和轨道往返，验证岸端装入一份原料、运动中的 IV 电炉消耗自身缓冲电量并完成配方、产物随原舱货柜跨维度、硬锁后移交到岸端一次。夹具在船上模拟乘员取放，岸端装卸和配方由正常服务端 tick 执行。检查三条 `VESSEL_PROCESSING PASS` 以及 `VESSEL_AUDIT COMPLETE vesselProcessing`，并确认后续 40 tick 装卸周期内岸端数量保持为一。

## 实体小行星

在 Forge 1.20.1 的 `forge` 目录运行。为首轮准备一个新的测试目录，按上文接受 EULA 和配置专用服。第二轮沿用同一测试目录、世界名和存档。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$asteroids = Join-Path $env:TEMP ia-asteroids-test
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$asteroids" "-Dastra.audit.mode=asteroids" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$asteroids" "-Dastra.audit.mode=asteroidsResume" :runServer
```

首轮用真实服务端 tick 和两个模拟玩家分别检查普通小岩体与大型中继站。测试包括碎片、飞船扫掠、贴墙落地、弹射物遮挡、出舱净空、单次采掘、激活去重，以及遗迹、托盘、劫掠者和突袭艇。中继站和劫掠者据点在新世界中没有岩体投影。在旧实体存档副本上运行重启阶段时，中继站仍应保留原投影和缺口。看到 `ASTEROID_AUDIT CHECKPOINT` 和 `ASTEROID_AUDIT COMPLETE asteroids` 后，再运行第二轮。第二轮应出现 `ASTEROID_AUDIT RESTORED` 和 `ASTEROID_AUDIT COMPLETE asteroidsResume`，确认岩体、突袭艇、三名初始船员的 UUID 以及采挖缺口和相邻岩石跨重启保留。首轮还会核对飞船旋转扫掠碰撞、重建网格与 35,937 个局部采样点。NeoForge 使用[同一套检查](neo/README.md)。若突袭艇已经靠岸，允许额外出现该艇唯一的驾驶员，核对其种类和固定 UUID。两轮都会自动关服，检查日志中没有 `ASTEROID_AUDIT FAIL`。此夹具使用服务端采挖接口，客户端输入和渲染需另外验证。

新世界额外核对 64 格扫掠、船钻撤权、手挖和船钻竞争同一格、舱内观察者重复进出订阅边界、重启后的竞争缺口。日志中的 `ASTEROID_EDITS` 记录 1,024 颗岩体、262,144 个缺口的未压缩序列化耗时与编辑数据字节数。纯 Java 采样可在仓库根目录用 JDK 17 或 21 运行。

```powershell
$classes = New-Item -ItemType Directory -Path (Join-Path $env:TEMP ("ia-belt-" + [guid]::NewGuid()))
$source = 'common/src/main/java/cn/minerealms/ImmersiveAstra/expedition'
javac -encoding UTF-8 -d $classes.FullName "$source/BeltField.java" "$source/BeltTiles.java" tools/server_fixtures/docking/compat/BeltSamplingAudit.java
java -cp $classes.FullName cn.minerealms.ImmersiveAstra.expedition.BeltSamplingAudit
```

`BELT_LAYOUT` 核对正负坐标的新旧区边界，`BELT_TILE` 按 1、4、16 个位置对比集中与分散的区块索引查询，模拟 5 分钟预热和 15 分钟采样，每组重复三次。计时范围为纯 Java 查询。

## 轨道地形采样

为 [#5](https://github.com/MineRealms/Rocket/issues/5) 准备一个空白专服目录。Forge 设置 `level-type=minecraft:normal`、`level-seed=988720` 和 `generate-structures=false`，从 forge 目录执行以下命令。NeoForge 使用本目录下 `neo/run.ps1` 的 `-Mode terrain`，提供同一测试环境的 WorkRoot、PackRoot 和一个未使用的 Run 名称。脚本会选择普通地形。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$terrain = Join-Path $env:TEMP ia-terrain-test
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$terrain" "-Dastra.audit.mode=terrain" :runServer
```

测试每 tick 直接调用采样器 32 次并逐点回放，跳过玩家资格与网络发包。加速运行可能出现慢 tick，不代表正式采样的帧耗。确认日志出现 `TERRAIN_AUDIT COMPLETE estimates=16384`、`remote_mca=0 v2=ok measured=1` 且没有 `TERRAIN_AUDIT FAIL`。停服后再检查主世界 `region`、`poi` 和 `entities` 中 region 坐标 X 127～192、Z −193～−127 的文件数应为零。出生点附近的正常世界文件不在检查范围内。

## 货运与船籍强停恢复

仅在专门准备的新测试副本执行。首轮在专用测试服 JVM 内调用 `Runtime.halt(86)`，不会正常关服。不要使用有玩家数据的目录。Forge 请按上文准备新的专服配置并把 `level-name` 设为 `ia-recovery`，在 `forge` 目录执行以下步骤。将 `$dir` 指向刚准备的测试目录。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$dir = Join-Path $env:TEMP ia-recovery-test
Set-Content -LiteralPath "$dir/.ia-recovery-test" -Value 'recoveryCrash' -Encoding ascii
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$dir" "-Dastra.audit.mode=recoveryCrash" :runServer
```

首轮 Gradle 应报告子进程异常退出。确认日志出现 `RECOVERY_AUDIT CRASH exit=86` 且生成 `ia-recovery/recovery.checkpoint` 后，在同一目录执行第二轮。

```powershell
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$dir" "-Dastra.audit.mode=recoveryResume" :runServer
```

NeoForge 请按 [NeoForge 夹具说明](neo/README.md) 向 `neo/run.ps1` 传入新 `-Run` 名称和 `-Mode recoveryBoth`，脚本会准备隔离目录并检查首轮退出。两个平台恢复时均需出现 `RECOVERY_AUDIT BUS PASS`、`RECOVERY_AUDIT FREIGHT PASS`、`RECOVERY_AUDIT KIT PASS`、`RECOVERY_AUDIT VESSEL PASS`、`RECOVERY_AUDIT RESCUE PASS` 和 `RECOVERY_AUDIT COMPLETE recoveryResume`，无 `RECOVERY_AUDIT FAIL`，且正常关服。

同一次强停覆盖七笔货运订单和两个交接方向各四个阶段。六条未提交船籍在检查点前构造，另两条完成提交后不再额外保存世界。重启后核对未提交记录的隔离、两侧库存合计 36 颗钻石及货物归属、旧签收单、部分投递和退款权限。另模拟同一地址的方块和总账归属错位，检查旧货不会被别人拆走，两名货主都能重新接回自己的库存。另有两艘 GT 配对船各装 13 和 17 颗钻石。一艘保留求救信标，另一艘通过母港预览和再次确认回收。夹具验证未确认、船员仍在舱内、非船主和泊位受阻时无法回收，再验证模拟船员的登录撤离。重启后核对两侧库存、配对件掉落、返程预留和同一波次去重。

现场打捞通过普通玩家命令执行。首轮检查 `RECOVERY_AUDIT FIELD PASS`，包括未授权、撤权、越距、满仓、重登和两船争抢。第二轮检查 `RECOVERY_AUDIT FIELD RESTART PASS` 与 `RECOVERY_AUDIT COMMISSION PASS`，核对救援船独得 12 颗钻石、母港回收 7 颗、另一船未获得货物。另构造只写入一侧日志的中断，重启后核对两船均被隔离，另外 5 颗钻石仍在原舱。

生存扣料使用 GT 总线中的 1 个启动器和玩家背包中的 468 件材料。先模拟日志写入被拒，再实际扣料。重启后核对 GT 总线、玩家存档、建船收据以及背包内的 3 根无关木棍。房主分支只用隔离的 `Data.Player` 样本测试读取。测试在专用服构造船损和离线登录位置，不模拟写盘途中断电、外部 AE2 网络持续运行或真实多人客户端。

## 通电的 AE2 货运桥

另起空白专服测试目录，Forge 在 `forge` 下执行两轮。两轮均正常关服，沿用相同的存档与模组。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$dir = Join-Path $env:TEMP ia-ae2-grid-test
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$dir" "-Dastra.audit.mode=ae2" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$dir" "-Dastra.audit.mode=ae2Resume" :runServer
```

NeoForge 使用 `neo/run.ps1` 的 `-Mode ae2Both` 和未用过的 `-Run` 名称。测试连接两个 IA 货运桥、ME 驱动器、物品与流体存储元件和创造能源元件。先核对断电拒绝搬运，再通电激活频道，经过游戏中的桥接器抽出 11 个具名铁锭和 3,000 mB 水。首轮需要出现 `AE2_GRID CHECKPOINT` 及 `AE2_GRID COMPLETE ae2`。重启后检查原始余量，将本地货物从发送总线移至接收总线，再通过桥接器插回 ME 网络，检查每次 2,000 mB 的限速、重复插入和最后的 17 个铁锭与 5,000 mB 水。期望 `AE2_GRID PASS` 和 `AE2_GRID COMPLETE ae2Resume`，无 `AE2_GRID FAIL`。总线之间的本地转运由夹具执行，此场景不模拟飞行。

### 小岩体与月面补充检查

在上述小岩体两轮中，查找 `ASTEROID_QUERY`、`65536 edits`、`ship drill` 和 `directional exposure`。同场与分散各测 1、4、16 个观察者，每种回放三次。查询摘要用于核对结果稳定性。耗时只包括空间索引查询，无法推算完整服务器的 MSPT 或客户端帧率。

天然碎片用独立的同一份主带存档，依次指定 `beltNatural`、`beltNaturalResume`。记录 `NATURAL_FRAGMENT CHECKPOINT` 与 `NATURAL_FRAGMENT RESTORED` 的 UUID。NeoForge 的合并入口为 `beltNaturalBoth`。

Forge 月面检查使用两个全新的 GCYR 测试世界，指定相同的 `level-seed`。对照组在世界的测试数据包中将 `data/immersiveastra/forge/biome_modifier/` 下的 `lunar_craters.json` 和 `lunar_remove_geode_craters.json` 覆盖为 `{"type":"forge:none"}`，运行 `lunarLegacy`。实验组不覆盖，运行 `lunarLocal`。不要在玩家存档里切换。各自核对 `LUNAR_AUDIT PASS`、生物群系、跨区块告警和运行目录下的 `lunar-heights.csv`。第一片月海以方块坐标 (5072, -8624) 为左上角，第二片平原由种子定位并输出至 `plains-heights.csv`。每片向东、向南各采 128 格。

### 旧档和区块负载

- `asteroidsUpgrade` 只用于保留旧中继投影、含 `asteroid-audit.dat` 且早于船载采掘测试的主带测试副本。检查旧矿坑、遗迹货桶、原短艇与船员，并对照远处新区域的混合生成规则。当前版本常规重启仍走 `asteroidsResume`，需要核对模块测试记录。
- `beltLoad` 在全新 Forge 世界中测试 1、4、16 个观察位置，同场与分散两组。每条航线前进八个区块，每 10 刻一次。服务端读取真实完整区块并编码原版带光照的区块包，同场同区块只生成一次，按接收人数累计编码字节。查看六行 `BELT_LOAD users=` 及 `BELT_LOAD PASS`。P95 单位为微秒，堆占用为字节，GC 为 JVM 全进程收集次数和毫秒数。区块首次生成包含邻域工作，采样也可能命中缓存。此场景没有建立网络连接、运行玩家视距内的全部区块或启动 GPU。

### 可选的舰炮回归

在全新的 `asteroids` 隔离服运行之前，将本次开发环境对应的格雷武库加入运行时。Forge 开发服使用相同映射的 `mrarmory-*-unobfuscated.jar`，放入该测试服的 `mods/`。NeoForge 使用 `run.ps1 -Mode asteroidsBoth` 时传入 `-ArmoryJar` 指向 NeoForge 武库。重启阶段保留同一个附属和世界。仅看到主带测试完成不能证明武库已加载。

首轮检查 `MODULE_AUDIT READINGS PASS`、`MODULE_AUDIT GUARD PASS` 与 `MODULE_AUDIT PASS`，重启检查 `MODULE_AUDIT RESTORED`。读数用例检查设备与挂点身份、工作模式、当前状态、可用能源、最近结果、撤权、超时和更换模块。具体指标见[舰炮状态](../../../docs/68-belt-laser-study.md#首版实现)。

### 无人班次返航

`vesselDock` 依次检查主带本地归港、到期出发和完整跨维返程。确认输出 `VESSEL SHIFT PASS local belt berth`、`VESSEL SHIFT PASS automatic dispatch`、`VESSEL SHIFT PASS unattended expiry` 和 `VESSEL_AUDIT COMPLETE vesselDock`。使用全新测试世界。跨维用例把班次剩余时间缩为 25 刻，正常航行、对接和岸电切换仍逐刻运行。
