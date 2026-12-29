# 主带联机性能采集

在仓库根目录运行。需要 Python 3.9 或更高版本、能运行单文件 Java 的 JDK 17 或 21、已启动的独立测试专服和实际玩家客户端。工具读取日志、JFR 和可选的客户端记录。它不会启动游戏、创建玩家、传送或加载区块。

## 测试安排

每版分别执行 1、4、16 客户端，同矿场 `shared` 和分散飞行 `dispersed` 各三轮。每版共 18 轮。使用同一份测试世界副本的等价起点，记录游戏版本、模组列表、视距、模拟距离、客户端分辨率和光影组合。分散飞行的起点间距应大于两倍视距，另记路线与速度。每轮使用新输出目录。

1. 让参与者登录专服并进入主带。确认服务器本轮日志从启动开始，含每次登录和退出记录。在服务器控制台执行 `jfr start`，待启动成功后开始采集。
2. 按以下示例运行。默认预热 300 秒、采样 900 秒、结束观察 60 秒。控制台打印 UTC 窗口。采样结束后让玩家离开主带，等待区块卸载。玩家断线或换人会使该轮标为不完整。
3. 观察期结束后在服务端执行 `jfr stop`，使用其输出的实际记录路径。原始 JFR 可能含连接地址，只在测试机保存。汇总文件不写用户名和连接地址。

```powershell
py -3 -B tools/multiplayer_metrics.py server --loader forge --log forge/run-server/logs/latest.log --players 4 --scenario shared --repeat 1 --out .local-cache/metrics/forge-shared-4-1
py -3 -B tools/multiplayer_metrics.py jfr .local-cache/metrics/forge-shared-4-1 D:/test/recording.jfr --java 'C:/Program Files/Java/jdk-21/bin/java.exe'
```

NeoForge 用 `--loader neoforge` 和本次专服的实际日志路径。两版的 `jfr` 子命令以采集机时间和 JFR 时间戳裁切同一窗口，建议在专服主机运行。每次采样用 `--interval` 指定秒数，默认 5。短时检查可指定 `--warmup 0 --duration 30 --cooldown 0`。正式回归使用默认时间。

## 服务器记录

- `samples.jsonl` 包含实际观察时间、登录人数、连接事件计数及采集延迟。程序按登录及离开记录管理当前名单，日志轮转会终止采集。仅有日志时不能确认玩家是否在主带，需人工核对参与者、位置与是否使用真人客户端。
- `summary.json` 包含采样时间窗、人数分布和 `stableRoster`。人数不足、换人或观测到假玩家时返回 2。输出仅代表这次采样，不能据此推断其他人数的性能。
- `jfr.json` 的 `averageTickMs` 是 Minecraft 周期性平均刻耗时的中位数、P95 和最大值。它不提供逐刻百分位数。缺少刻事件或首末刻事件跨距小于窗口的 90% 时返回 2。
- `gcCollections` 计数 JVM 回收事件，`gcPauseMs` 和 `gcPauseSumMs` 来自 GC 暂停事件。无事件时相应分位数为 null。按事件起始时间归入采样窗口。
- `chunkGenerationMsByStage` 分阶段统计生成事件。它不包含已有区块读盘和客户端就绪等待。没有生成事件时保留空对象。
- `packetBytesBySecond` 每行依次为窗口内秒序号、发送字节、接收字节。按实际出现的包计数。各协议包的数量与字节总和在 `packetCountsAndBytes`。Forge 使用数字协议和包编号，NeoForge 使用名称。若 JFR 只提供网络摘要，查看 `networkSummaries` 及其收发字节总数。不要把摘要和逐包统计相加，缺失事件也不能当作零流量。包大小为游戏记录值，不等于网卡实际流量。

Forge 可选用已配置的本机 Rosetta 专服桥。在 `server` 命令后加 `--bridge-port 48796 --token-file D:/test/RosettaRemoteDebugBridge/remote-token.txt`，以实际桥端口和令牌文件为准。桥使用现有 `flight_probe.py` 与 `srg_probe.py`，仅查询服务端真实玩家、假玩家、主带人数、刻计数、平均刻耗时和每维度已加载区块数。先核对预热和采样的主带人数，结束后对照 `cooldown` 区块数量。主带无人后仍加载的区块需结合常驻区块票检查。NeoForge 本工具使用 JFR 和日志，未接入 Rosetta。

## 每台客户端单独采样

客户端的显存和帧时间不能从专服推出。每台测试机保持时间同步，记录与服务端采样窗口的偏移。多客户端同机时，显存数据只算一次。

```powershell
py -3 -B tools/multiplayer_metrics.py client --gpu --out .local-cache/metrics/client-01
```

`--gpu` 需要本机的 `nvidia-smi`，读每张显卡的已用显存，单位 MiB。它包含其他进程的占用。若采集器在预热结束后启动，可设 `--warmup 0`，按剩余时间设置 `--duration`。

Forge 使用已有 Rosetta 客户端时，先确认该测试实例中的 `flight-validation-frames.jsonl` 是新文件。现有探针启动时会覆盖同名文件。按实例设置 `ROCKET_BRIDGE_PORT` 和 `ROCKET_BRIDGE_TOKEN_FILE`。采样前启动探针，采样后停止并读取记录。

```powershell
py -3 -B tools/flight_probe.py exec tools/probes/trace_frames.java
py -3 -B tools/flight_probe.py exec tools/probes/stop_trace.java
py -3 -B tools/multiplayer_metrics.py frames D:/test/flight-validation-frames.jsonl --skip 300 --duration 900 --out .local-cache/metrics/client-01/frames.json
```

两版都可读取已有的 PresentMon CSV，要求含 `ProcessID`、`TimeInSeconds`、`MsBetweenPresents` 列。用本次客户端的实际进程号，按抓取开始到采样开始的实际偏移调整 `--skip`。

```powershell
py -3 -B tools/multiplayer_metrics.py frames D:/test/presents.csv --presentmon --pid 12345 --skip 300 --duration 900 --out .local-cache/metrics/client-01/presents.json
```

帧报告包含中位数、P95、最大值及记录帧时长之和。渲染事件和呈现间隔的口径不同，比较时保持来源一致。首包到客户端就绪、订阅重建和网格释放仍需要额外的客户端事件记录。本工具不把生成耗时或网络摘要替代为这些指标。
