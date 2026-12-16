# 扭曲场发电机独立服测试

只在独立的测试目录运行。夹具会预约空间站、放置和拆卸方块、设置区块强加载并自动停止服务器。用本地已配置的开发服环境，监听地址设为 `127.0.0.1`，端口设为 `0`。不要指向玩家存档。

## Forge 1.20.1

在 `forge` 下运行。需要联测时将格雷武库对应的开发版 jar 放在测试目录的 mods 文件夹中。

```powershell
$dir = Join-Path $env:TEMP 'ia-warp-test'
$init = (Resolve-Path ../tools/server_fixtures/warp/forge.gradle).Path
.\gradlew.bat --no-configuration-cache -I $init "-Dastra.audit.dir=$dir" :runServer
```

## NeoForge 1.21.1

先构建 IA、文明和盗贼的生产 jar。使用 MineRealms GCYR 的开发服，沿用 [NeoForge 联测](../docking/neo/README.md) 的模组锁定清单。Gradle 初始化脚本把夹具打入临时副本，游戏目录为 `$fixture/game`。以下命令从 GCYR 仓库执行，`$root` 指向 IA 仓库，`$pack` 指向本地 NeoForge 依赖包。

```powershell
$fixture = Join-Path $env:TEMP 'ia-warp-neo'
$jar = (Get-ChildItem "$root/neoforge/versions/1.21.1-neoforge/build/libs" -Filter 'immersiveastra-neoforge-*.jar').FullName
.\gradlew.bat --no-configuration-cache -I "$root/tools/neo-mods.init.gradle" `
  "-PastraNeoMods=$pack/mods" "-PastraNeoServerExtras=$pack/server-extras" `
  -I "$root/tools/server_fixtures/warp/neoforge.gradle" "-PbeltAuditHome=$fixture" `
  "-PbeltAuditRepo=$root" "-PbeltAuditJar=$jar" :1.21.1-neoforge:runServer
```

联测格雷武库时追加 `"-PbeltAuditArmory=$armoryJar"`。两个版本都要在同一测试目录中连续运行两次。

## 如何判读

- 首次运行应打印 `WARP COMPLETE` 并写入 `warp-credit.test`。首轮搭建北向的 528 块结构，向启动仓注电，输入晶匣，阻挡再清空光柱，核算四个 GT 动力仓的余额。测试主动填满仓、触发维护故障、腾出一包空间，最后移除维护仓。
- 第二次应打印 `WARP RESUME COMPLETE`。读取已保存的机器，对照测试文件核算余量，解除四个区块的强加载，等实际卸载后再读取主控。
- 有 `WARP FAILURE` 或缺少相应完成标记都视为失败。检查日志，不能只看 Gradle 退出码。
- 夹具模拟站点就绪，直接提供物料。它验证配方登记、机器运行和仓内 EU 结算，不覆盖完整生存科技树、外部电缆损耗、玩家权限、客户端光影或低帧率情况。
