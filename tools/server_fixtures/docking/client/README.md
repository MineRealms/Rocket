# 活动飞船客户端冒烟

在可以正常进入主带、未装配磁石船的测试客户端里准备一份已关闭的单人测试世界。客户端需要真实图形环境。准备脚本只把测试世界及配置复制到新目录，不复制模组、调试桥和截图。探针只在带标记的 `saves/IA-Cabin` 副本中运行。它会切换创造模式、放置方块并在结束时关闭游戏。

以下命令在项目根目录用 PowerShell 7 执行。为每次测试指定不同的输出目录。按本机配置传入 JDK、依赖缓存及可选的 FTB Maven 仓库。Forge 和 NeoForge 串行启动。

```powershell
$root = (Resolve-Path .).Path
$test = "$root/tools/server_fixtures/docking/client"
$forgeHome = Join-Path $env:TEMP "ia-cabin-forge-$(Get-Date -Format yyyyMMdd-HHmmss)"
& "$test/prepare.ps1" -Loader forge -TestClient $env:IA_FORGE_TEST_CLIENT -World $env:IA_FORGE_TEST_WORLD -Output $forgeHome
& "$root/forge/gradlew.bat" -p "$root/forge" -I "$test/client.gradle" "-PiaCabinHome=$forgeHome" --no-configuration-cache :runClient
```

复测 RocketFlow 时，准备一个已经安装 Oculus 并配好光影包的测试客户端。更换 `$forgeHome`，在准备命令增加 `-RocketFlow RocketFlow_ROCKET.zip`，按本地文件名调整。只修改副本中的光影设置。检查客户端日志，确认实际加载的光影包。

NeoForge 使用与[主带专服夹具](../neo/run.ps1)同版本的 GCYR 开发工程和 IA 主模组制品。令 `IA_NEO_PACK` 指向包含 `mods` 和 `client-extras` 锁定清单及依赖的目录，`IA_NEO_JAR` 指向本次构建的 IA 主包。客户端需要客户端版 AssimpLoader。

```powershell
$neoHome = Join-Path $env:TEMP "ia-cabin-neo-$(Get-Date -Format yyyyMMdd-HHmmss)"
& "$test/prepare.ps1" -Loader neo -TestClient $env:IA_NEO_TEST_CLIENT -World $env:IA_NEO_TEST_WORLD -Output $neoHome
$neoArgs = @('--no-configuration-cache', '-I', "$root/tools/neo-mods.init.gradle",
    "-PastraNeoMods=$env:IA_NEO_PACK/mods", "-PastraNeoClientExtras=$env:IA_NEO_PACK/client-extras",
    '-I', "$test/client.gradle", "-PiaCabinHome=$neoHome", "-PiaCabinJar=$env:IA_NEO_JAR",
    ':1.21.1-neoforge:runClient')
& "$env:IA_WORK_ROOT/gcyr-run.ps1" -GradleArguments $neoArgs
```

测试会在主带 `86 224 92` 附近组装一艘带玻璃、普通箱和潜影盒的磁石船。位置已占用会中止。服务端调用船体的潜行交互入口。测试角色的背包需事先清空绿宝石。探针确认客户端显示 `CargoScreen`，并核对第 10 号槽的 7 颗绿宝石。通过客户端快捷转移将绿宝石取到背包，等服务端核实后放回原位，检查日志中的 `TRANSFER PASS`。登船再离船时会核对箱内仍有 7 颗绿宝石。该步骤不模拟鼠标瞄准，也不替代双人联机、翻滚和跨维航行测试。

验收时核对游戏正常退出、无新崩溃报告，`game/logs/latest.log` 或控制台中包含 `CABIN_CLIENT SHIP`、`WINDOW PASS`、`BOARD PASS`、`EXIT PASS`、`CABIN_CLIENT COMPLETE`，无 `CABIN_CLIENT FAIL` 和 `TIMEOUT`。检查输出目录下 `game/screenshots` 中的 `outside.png`、`window.png`、`inside.png`。分别确认外部船体、隔窗货架控制台和舱内视角。控制台应显示 A2 货架占用 4 格、物品总数 50、空余货位 23。正常构建不要传测试初始化脚本，正式产物不应包含 `CabinProbe`。

### 创造栏和航务操作台

给 `prepare.ps1` 加 `-IncludeUI` 可在离船后继续检查界面。测试沿用副本的语言设置，建议分别用简体中文和英语运行。它会逐个选择 IA 的九个标签，检查是否同页，再从服务端打开航务操作台，检查班次时长、搜索、打捞的取消路径和无目的地时的穿梭预约。最后仅核对聊天栏中的命令草稿，不发送。

日志中应同时出现 `IA_CREATIVE PASS`、`IA_ACTIONS_CLIENT PASS` 和 `CABIN_CLIENT COMPLETE`。检查副本截图目录下的 `creative-*.png`、`actions-*.png` 和货舱的 `window.png`。若整合包内其他模组调整了标签顺序或分页容量，应同时核对日志里的实际页码。
