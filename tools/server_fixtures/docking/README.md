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

- `flight` 应出现 `DOCK_AUDIT COMPLETE failures=0`，且不得出现 `DOCK_AUDIT EXCEPTION`。使用两个服务端模拟玩家。穿梭艇逐刻调用飞行校验。C20 直接从轨道进近开始。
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

## 活动船体与运行中的机器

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

## 实体小行星

在 Forge 1.20.1 的 `forge` 目录运行。为首轮准备一个新的测试目录，按上文接受 EULA 和配置专用服。第二轮沿用同一测试目录、世界名和存档。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$asteroids = Join-Path $env:TEMP ia-asteroids-test
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$asteroids" "-Dastra.audit.mode=asteroids" :runServer
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$asteroids" "-Dastra.audit.mode=asteroidsResume" :runServer
```

首轮通过服务端真实 tick 和两个模拟玩家验证岩体、碎片、运动碰撞、一次性采挖、同一岩体的激活去重，以及遗迹、托盘、劫掠者和突袭艇的兼容性。看到 `ASTEROID_AUDIT CHECKPOINT` 和 `ASTEROID_AUDIT COMPLETE asteroids` 后，再运行第二轮。第二轮应出现 `ASTEROID_AUDIT RESTORED` 和 `ASTEROID_AUDIT COMPLETE asteroidsResume`，确认岩体、突袭艇、三名船员的 UUID 以及采挖缺口和相邻岩石跨重启保留。首轮还会核对飞船旋转扫掠碰撞、重建网格与 35,937 个局部采样点。NeoForge 使用[同一套检查](neo/README.md)。两轮都会自动关服，检查日志中没有 `ASTEROID_AUDIT FAIL`。此夹具使用服务端采挖接口，客户端输入和渲染需另外验证。

## 轨道地形采样

为 [#5](https://github.com/MineRealms/Rocket/issues/5) 准备一个空白专服目录。Forge 设置 `level-type=minecraft:normal`、`level-seed=988720` 和 `generate-structures=false`，从 forge 目录执行以下命令。NeoForge 使用本目录下 `neo/run.ps1` 的 `-Mode terrain`，提供同一测试环境的 WorkRoot、PackRoot 和一个未使用的 Run 名称。脚本会选择普通地形。

```powershell
$init = (Resolve-Path ../tools/server_fixtures/docking/forge.gradle).Path
$terrain = Join-Path $env:TEMP ia-terrain-test
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$terrain" "-Dastra.audit.mode=terrain" :runServer
```

测试每 tick 直接调用采样器 32 次并逐点回放，跳过玩家资格与网络发包。加速运行可能出现慢 tick，不代表正式采样的帧耗。确认日志出现 `TERRAIN_AUDIT COMPLETE estimates=16384`、`remote_mca=0 v2=ok measured=1` 且没有 `TERRAIN_AUDIT FAIL`。停服后再检查主世界 `region`、`poi` 和 `entities` 中 region 坐标 X 127～192、Z −193～−127 的文件数应为零。出生点附近的正常世界文件不在检查范围内。
