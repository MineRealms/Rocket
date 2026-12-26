# Director 展示存档执行手册

日期：2026-12-25
适用仓库：`H:\MinecraftMods\ROCKET`
关联规划：[`70-showcase-save-plan.md`](70-showcase-save-plan.md)

这份手册把展示存档的启动、导演拍摄和验收拆开。现有 `harbor84` 片子已经证明 Director 的演员、相机、固定 20 TPS 和视频导出链路可用；它没有证明货运、发射、空间站或跨星球工作流已经运行。动态镜头只能在对应的实际游戏状态验收后拍摄。

## 1. 两个展示世界

| 路径 | 用途 | 已有证据 | 不能据此声称 |
| --- | --- | --- | --- |
| `.local-cache/iv-port/magic-client/saves/IV-Launchworks-Arcana` | Director + KubeJS 的临海制造港/Arcana 地面基座 | `Arcana-Film/verification.json`：`harbor84`、5,040 帧、60 FPS、固定 20 TPS、13 名演员 | 演员不会触发机器、火箭或货运；旧片不是完整物流闭环 |
| `.local-cache/showcase-20261213/client/saves/Immersive-Astra-Showcase-1.20.1` | Rosetta 展示夹具和静态总览 | `tools/server_fixtures/showcase/RESULTS.md`：目录、方块、火箭和轨道展台检查 | 没有 Director `harbor` 场景；不证明发射、卸货或乘员/货运行程 |

不要把第二个夹具世界当成 Arcana Film 的拍摄存档。要拍演员和导演镜头，使用第一个世界；要拍夹具目录截图，使用第二个世界的现有工具。

## 2. 开拍前检查

在 PowerShell 中执行，所有路径都相对仓库根目录：

```powershell
Set-Location H:\MinecraftMods\ROCKET

# 不要让两个开发客户端/服务器同时占用内存或锁住存档
Get-Process java,javaw -ErrorAction SilentlyContinue |
  Select-Object Id,ProcessName,Path

# 当前实际的 Arcana 压缩包在这里。docs/70 中的 arcana-release 路径是解压目录，先确认文件存在。
$arcanaZip = Join-Path (Get-Location) '.local-cache\iv-port\IV-Launchworks-Arcana.zip'
Test-Path $arcanaZip
Get-FileHash $arcanaZip -Algorithm SHA256
python -m zipfile -t $arcanaZip

# Director 资产和上一条已验收片子的证据
Test-Path '.local-cache\iv-port\Launch-Arcana.cmd'
Test-Path '.local-cache\iv-port\magic-client\saves\IV-Launchworks-Arcana\level.dat'
Test-Path '.local-cache\iv-port\film-kit\client\config\director\shots\harbor84.json'
Get-Content -Encoding utf8 '.local-cache\iv-port\Arcana-Film\verification.json' |
  ConvertFrom-Json | Select-Object shot,keys,sequence,timeline,localSkins
```

当前压缩包 SHA-256 为 `C2817A4978F5B4989D107D7882B5A58355C7ED3230C3680F86A69F6B3C8983C3`。拍摄前后应保持这个值不变；游戏只写入解压后的 `magic-client` 副本。

如果需要完全隔离的副本，先把压缩包解压到新的目录，再将该目录作为 `magic-client\saves` 下的世界。`Launch-Arcana.cmd` 当前固定使用 `.local-cache\iv-port\magic-client`，所以不要以为它会自动读取任意新目录；隔离副本要同时复制整个 `magic-client` 运行目录并调整工作目录后再启动。没有隔离目录时，不要直接对原始压缩包做游戏内保存。

## 3. 启动 Arcana Director 客户端

已有启动脚本会检查世界、加载 `magicplay.gradle`、使用 4 GiB 堆、单 worker 和无守护进程：

```powershell
Set-Location H:\MinecraftMods\ROCKET
& '.local-cache\iv-port\Launch-Arcana.cmd'
```

脚本实际执行的是：

```text
forge\gradlew.bat -I ../.local-cache/iv-port/magicplay.gradle :runClient
  -PquickPlay=IV-Launchworks-Arcana -PdevClientHeap=4096m
  --max-workers=1 --no-daemon --no-configuration-cache --console=plain
```

进入世界后，等待临海制造港区块完全载入，再确认是未开放局域网的私人单人世界。Director 的固定步长时钟和 KubeJS 演员只在这个环境可用。

## 4. Director 基线镜头 `harbor84`

### 4.1 载入场景并检查演员

```mcfunction
/director reload
/director list
/director actors list
/director clock
/director actors stop
```

预期 `actors list` 包含 `harbor`，演员数量为 13。`/director clock` 应显示可用的 `fixed` 模式。若场景列表为空，先检查 KubeJS/Director 日志，不要继续录制。

### 4.2 预览

```mcfunction
/time set day
/weather clear
/tp @s -22 81 -61
/director anchor set port
/director track off
/director actors stop
/director actors play harbor
/director preview harbor84 port
```

检查镜头开头、演员走位、工具动作和临海制造港主体没有黑帧或穿模。用 `/director stop` 结束预览。

### 4.3 录制

重新开演，保持窗口可见且不要打开菜单：

```mcfunction
/director actors stop
/director actors play harbor
/director clock fixed
/director movie harbor84 60 cpu
```

录制完成后，在客户端实例目录查找 `director/movies/<shot>-<timestamp>/video.mp4` 和 `complete` 标记。不要只看文件存在；至少执行：

```powershell
ffprobe -v error -select_streams v:0 -count_frames `
  -show_entries stream=codec_name,width,height,r_frame_rate,nb_read_frames `
  -of json '<实例目录>\director\movies\<shot>-<timestamp>\video.mp4'
```

基线验收值：`1280x720`、`60/1`、`5040` 帧、84 秒、H.264；同时保留 Director 的时间戳/矩阵报告，确认 `repeatedSamples=0`。已有基线文件是 `.local-cache/iv-port/Arcana-Film/verification.json`，其中 `harbor84` 的 `serverTicks` 和 `clientTicks` 均为 `1680`。

## 5. 动态展示的拍摄顺序

每条动态镜头都要先完成游戏内验收，再执行 Director 命令。把每次验收写入拍摄目录，例如：

```text
.local-cache/iv-port/director-showcase-20261225/
  shot-01-noc/
    order.json
    inventory-before.json
    inventory-after.json
    signal-log.txt
    director.log
  shot-02-earth-processing/
  ...
```

推荐顺序和最低证据如下：

| 镜头 | 进入拍摄前必须成立 | 必须留存 |
| --- | --- | --- |
| 01 NOC 接单 | 节点编辑器加载真实端点，工作流有订单 ID | 订单 JSON、端点列表、信号状态 |
| 02 地球矿处理/HPIC | 输入库存减少，机器实际运行，成品库存增加 | 前后库存、配方/能量/流体记录 |
| 03 P-01 发射 | 在当前版本单独完成发射、燃料消耗和回收/落点验证 | 发射日志、燃料差异、实体/轨迹证据 |
| 04 Homeport 1 | `Commissioned=1` 且至少一个舱段完成，实际轨道区块已载入 | SavedData、舱段列表、轨道坐标截图 |
| 05 自动装卸 | 发货端扣除物品，接收端收到同一批次，回执状态完成 | 两端库存、装载/到达/卸货信号 |
| 06 月球维修 | 低重力环境和缺货等待/故障状态可复现 | 订单、环境参数、维修输出 |
| 07 火星农业/厨房 | 作物、供水、GTMFO/农夫乐事/Diet/SoL 的实际兼容结果已记录 | 食物注册表/配方、生产库存、玩家饮食记录 |
| 08 金星化学 | 高温限制和过滤器消耗实际发生 | 环境限制、过滤器前后库存、化学产物 |
| 09 返回地球 | 到达回执写入，后续工作流继续，库存差异可解释 | 返回订单、回执、最终库存清单 |

演员场景只负责走位和表演，不能代替这些验收。`harbor` 的右键动作默认也是表演动作；除非脚本显式启用交互，否则不会点击机器或发放物品。

动态镜头在同一客户端录制时，沿用第 4 节的锚点和固定时钟命令：

```mcfunction
/director anchor set <本镜头锚点>
/director track off
/director preview <镜头ID> <本镜头锚点>
/director stop
/director movie <镜头ID> 60 cpu
```

## 8. 2026-12-26 隔离副本实机验收

本次使用的隔离运行目录是 `.local-cache/director-showcase-20261225/client`，世界名为
`Immersive-Astra-Director-Showcase-2026-12-25`。原始压缩包没有被游戏写入，SHA-256 仍为
`C2817A4978F5B4989D107D7882B5A58355C7ED3230C3680F86A69F6B3C8983C3`。

导演命令通过 Forge 客户端命令分发器执行，依次确认了 `reload`、镜头列表、演员控制、时钟、锚点和 `harbor84` 预览。实机证据如下：

| 项目 | 状态 | 证据 |
| --- | --- | --- |
| `harbor84` Director 动态片 | `PASS` | `director/movies/harbor84-20261226-130200-370/video.mp4`，存在 `complete` |
| 视频编码验收 | `PASS` | H.264，`1360x768`，`60/1`，`5040` 帧，`84.000000` 秒；`video.mp4.stats` 为 `serverTicks=1680`、`clientTicks=1680` |
| 港口导演预览 | `PASS` | `screenshots/showcase-harbor84-preview.png` |
| P-01 发射台画面 | `STATIC` | `screenshots/showcase-p01-pad.png`；只确认结构和画面，没有发射燃料差异 |
| Homeport 1 | `BLOCKED` | `evidence/station.json`：`RESERVED`、`commissioned=false`、`completedDecks=0` |
| 近地轨道区块 | `BLOCKED` | `evidence/orbit.json`：维度存在，但 `forcedChunks=0`、`loadedChunks=0` |
| 自动货运/装卸 | `BLOCKED` | `evidence/station.json`：货运账本 `freightViews=0`，没有可验收的在途订单或回执 |

当前隔离副本可以重放地面 Director 片段，但不能把演员镜头解释为空间站、发射、装卸或跨星球闭环。要继续拍摄第 04--09 镜头，必须先在副本中完成真实舱段建造、轨道区块加载、货运端点和库存前后差异，再重新录制。

## 9. 静态夹具截图路径

只需要目录、火箭台或轨道展台截图时，使用独立夹具，不要把它混入 Arcana 演员片：

```powershell
Set-Location H:\MinecraftMods\ROCKET
& '.\tools\server_fixtures\showcase\open_showcase.cmd'
```

Rosetta 已启动并且客户端可连接时，可以用现有导览工具定点截图：

```powershell
python -B tools\server_fixtures\showcase\client_tour.py `
  --game-dir .local-cache\showcase-20261213\client `
  --capture launchpad `
  --position 0 80 0 0 0
```

该工具的输出是截图和结构检查，不是物流或发射闭环证明。夹具世界的限制和已有结果见 `tools/server_fixtures/showcase/README.md` 与 `RESULTS.md`。

## 10. 通过/静态/阻塞标记

验收报告只能使用以下三种状态：

- `PASS`：有实际游戏状态、前后库存/状态差异和可重放日志。
- `STATIC`：只确认了结构或镜头画面，未运行对应系统。
- `BLOCKED`：运行前置条件不满足，记录缺少的端点、区块、配方或日志。

当前仓库可以直接标为 `PASS` 的是 Director `harbor84` 拍摄链路；地面展台和 Arcana 园区可以标为 `STATIC`。在没有新的服务端/客户端证据前，P-01 完整发射、Homeport 委托、自动装卸和跨星球闭环必须保持 `BLOCKED` 或 `STATIC`，不能用演员镜头代替。

## 11. 收尾

```mcfunction
/director actors stop
/director track off
/director stop
```

关闭客户端后，重新计算原始压缩包哈希并归档新生成的日志、镜头报告和快照。视频和大型存档只放在 `.local-cache/iv-port/director-showcase-<日期>`，不要把生成物提交到 Git。
