# NeoForge 1.21.1 独立服货舱测试

从 Rocket 根目录使用 PowerShell 7。先生成最新 NeoForge IA 主包和 `astra-civilization`、`astra-thief` 附属包。工作目录需有可离线运行的 `gcyr-run.ps1`、同级的 GCYR 源码目录和已授权的 NeoForge 测试服。运行时依赖使用 `tools/neo-mods.init.gradle` 校验的 `mods` 与 `server-extras` 两个目录，不加载客户端扩展。

```powershell
$run = @{
    WorkRoot = 'D:/astra/work'
    PackRoot = 'D:/astra/Rocket/.local-cache/neoforge-1.21.1-official'
    Run = 'hull01'
}
& ./tools/server_fixtures/docking/neo/run.ps1 @run
```

默认从 `<WorkRoot>/ia-planet-probe/neo/game` 读取已有的 `eula.txt`，可用 `-AuthorizedGame` 指定其他已授权测试服。启动器仅复制已有授权文件，游戏运行在 `<WorkRoot>/belt-neo-audit/<Run>/game`，绑定本机随机端口。每次新测试选用未使用过的 Run，保留旧的存档和日志。

脚本从 Forge 的 `SalvageAudit.java` 读取共用的 `aim` 至 `resume` 方法。GCYR 的独立测试任务编译这些方法和同包的 `SalvageStress.java`，将测试类加入 `<Run>/lib` 里的 IA 副本，以便访问包内接口。主包、GCYR 的源码集和两个附属包保持原样。

- `beltStart.log` 包含 1、4、8 个活动货舱的移动耗时和同步开销、区块票据、四向共 400 次复原及切离、两名玩家的碰撞和权限、实例封存与中断日志。检查 `BELT_STRESS PASS`、`BELT_PERF`、`BELT_HULL CHECKPOINT`。
- 测试服自动关服，再用相同存档启动。检查 `beltResume.log` 的 `BELT_HULL RESTORED` 和 `BELT_AUDIT COMPLETE beltResume`。该阶段验证持久化、货桶出入、还原、重新切离、物流派发和中断恢复。
- 分步调试可先用 `-Mode beltStart`，再用同一 Run 和 `-Mode beltResume`。若恢复流程已改变存档，重试请另选新的 Run。

`BELT_STRESS MOTION` 记录同轮批量更新各数量货舱的耗时。初始同步量仅计公开几何 NBT，不包含协议头、压缩和实体运动包。主流程有两名模拟玩家，压力测试额外生成 1、4、8 名甲板乘员。WIRE 行统计位置包有效载荷，无法测量真实网络或客户端渲染帧率。

### 在测试服加装外部物理模组

先按[接口检查说明](../compat/README.md)准备校验过的可选 jar。使用 PowerShell 7 直接调用脚本，参数 `-Physics create21,sable` 可以一起加载两者。加 `-Mode beltStart` 只跑首轮，在普通夹具完成后检查机械动力的跨区块实体包围盒、Sable 铁块装配与活动舱避让。`-PhysicsRoot` 可指向自备目录。缺少文件或 SHA-512 不一致时脚本会提前退出。依赖只加入测试服运行路径。

## 实体小行星

用一个新的 Run 名称执行 `& ./tools/server_fixtures/docking/neo/run.ps1 @run -Mode asteroidsBoth`。脚本会启动两次本地服，第二次使用第一次生成的世界。首轮核对岩体碰撞、旋转船体扫掠、多人采矿、几何数据同步和劫掠点。重启后核对原来的岩体、三名船员和劫掠艇 UUID，以及已采掘的位置。两份日志分别要有 `ASTEROID_AUDIT COMPLETE asteroids` 和 `ASTEROID_AUDIT COMPLETE asteroidsResume`。测试在 CPU 上重建网格，不含客户端画面或输入。
