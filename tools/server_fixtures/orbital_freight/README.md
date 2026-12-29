# 货运、遥测与电梯专服回归

从仓库根目录用 PowerShell 启动。环境需要仓库的开发模组包以及 Forge 开发构建使用的 JDK 17。可用 `-Gradle` 和 `-JavaInstallations` 指定现有 Gradle 与 JDK 路径。先用 `devBundleStatus` 核对依赖。

```powershell
.\tools\server_fixtures\orbital_freight\run.ps1 -RunRoot D:\astra-qa\cargo -AcceptEula
```

脚本只使用指定目录中的新测试世界和本机端口，已有世界可用于对应的重启阶段。测试专服会在完成断言后关闭。脚本只在测试世界里建立设备和模拟故障。重型电梯相关阶段在测试目录开启 `machines.highTierContent`。测试 Java 源只在这个 Gradle 入口载入。

| 阶段 | 验证 | 通过标志 |
| --- | --- | --- |
| `pipeworkshop` | 超平坦 EV 耐压层板车间，两轮真实成型机生产、锡管分流和两路成品箱核对，输出可玩存档和工作流 JSON | `PIPE WORKSHOP PASS` |
| `relayflight` → `relayservice` → `relayresume` | L-10 从 LP-1 入轨，断电回传、维护到期、红石续期、两次重启 | `ASTRA L10 DEPLOYMENT PASS`、`ASTRA L10 SERVICE PASS`、`ASTRA L10 RELAY RESTART PASS` |
| `s50supply` | S-50 常规补给，H1 签收、越权拒绝、原物品 NBT 与落地回收 | `S50 PASS s50supply` |
| `accesscoast` → `accessdock` → `accessresume` | C-20 同船在升空和靠泊后各重启一次，拆建、撤权、取消退款与改址 | `ASTRA UPLINK COAST PASS`、`ASTRA UPLINK DOCK PASS`、`ASTRA UPLINK ACCESS PASS` |
| `accessparty` | 通过 `-ExtraRuntimeJar` 传入开发映射的 FTB Teams 和 FTB Library。退队、跨队授权和三船争泊 | `ASTRA PARTY ACCESS PASS` |
| `signal` → `signalresume` | EV 实体布线与断线，IV 无线 64 格和中继，单主控所有权，真实 GT 管输送、计量、节点开关和重启 | `ASTRA SIGNAL PASS` |
| `dock` | EV 成型压机、C-20 货运、IV 装配舱、地面断电着陆与供电卸货整趟运行 | `ORBITAL_LOOP PASS` |
| `supplydemo` | 轨道装配舱缺料触发节点，地面 GT 成型机通过锡管供货，C-20 远程补货，轨道成品返回地面。全程以实体库存和签收记录为凭据，签收后点亮信号灯。输出超平坦存档和工作流 JSON | `ORBITAL_LOOP PASS` |
| `custody` → `custodyresume` | 地面被动产线、受控货运、轨道专用仓口和公开卸货的闭环。检查所有面向、缓存旧接口、重复交接、拆换端点、巡检分类，并在同一存档重启后复核库存与回执 | `CUSTODY PASS` · `ORBITAL_LOOP PASS` |
| `checkpoint` → `resume` | 同一趟 C-20 航班在地面断电时保存退出。重启找出原飞船及运单，再供电入库并回收 | `ORBITAL_LOOP PASS` |
| `elevatorcrew` | UV 和重型电梯专服客运，双向连续骑乘、同一轿厢身份、单次换维及运行中轿厢丢失后的安全恢复。另测单井供电选舱、并行物品上行、流体下行与跨维信号。 | `ASTRA_ELEVATOR_CREW PASS`、`ASTRA_ELEVATOR_SIGNAL PASS`、`ASTRA_ELEVATOR_FREIGHT PASS` |
| `faults` | 预留运单超时、主动撤销、轨道满仓和拆端后的返货。另检查工作流必填项、输入超时、远端区块加载、UV／重型终端自动成型、施工障碍、主控拆换及 LuV 研究门槛 | `ASTRA_*_REGRESSION PASS` · `ORBITAL_LOOP PASS` |
| `s50first` → `s50resume` | 让已有远地点飞船继续跑真实实体逻辑，分四次签收 128 块，检查重启后的建材、余料、返航、自动成型及历史回收事件 | `S50 PASS` · `ASTRA_S50_RECOVERY_REGRESSION PASS` |
| `commissioningflight` | 成型 GT 发射场组装、装填、发射及回收四趟 S‑50，接续轨道自动施工和首批双向货运 | `ASTRA_COMMISSIONING PASS` |
| `commissioningresume` | 用已签收首批上行的施工测试世界重新启动，校验保存的建材、电量和签收记录，再实运首批下行 | `ASTRA_COMMISSIONING PASS` |
| `auditfixes` | GT 配方和实物制造、月原采水、无人泊位碰撞、运单托管、施工员离站及交接、空船装货前撤权 | `ASTRA AUDIT FIXES PASS` |
| `c20refit` | C‑20 地球轨道货运结束后，翻修实际回收的返回舱，装配第二套并走同一补货路线 | `ORBITAL_LOOP PASS` |

默认运行重启闭环、故障用例和 S-50 两阶段。用 `-Stage` 单跑某个阶段。C-20 原料和成品都由实际 GT 设备加工，闭环工作流会输出为测试目录下的 JSON。故障注入会填满接收总线并移除它，触发游戏内返货逻辑。S-50 测试从可持久化的滑行段开始，复核操作时需要完整发射台的现场测试。

信号用例使用同一测试根目录，先运行 `-Stage signal`，再运行 `-Stage signalresume`。第一阶段在超平坦搭 EV 与 IV 中心以及原生 GT 管线，第二阶段加载原存档复核连接和累计读数。

以下保管与工厂演示说明记录旧的仓库交接流程。新版本导入的仓库交接卡会锁定，相关演示等待改为实体管线。保管用例使用同一测试根目录，先运行 `-Stage custody`，再运行 `-Stage custodyresume`。第一阶段生成可导入的 `custody-workflow.json`。C-20 在专服用例中加速推进，仍经过实际发射、轨道取送货、断电等候、供电卸货和回收。

用 `-Stage showcase -SeedWorld <已完成 custody 的 world 目录>` 创建 [三工作流演示](../../../docs/48-factory-showcase.md)。它验证两条成型线、轨道仓补货、自动双向货运、3:1 地面分拣、提示灯和再次派单，输出能导入的三份 JSON。

## 客户端验收

1. 使用含 JEI 的开发客户端，打开遥测中心的工作流。新建「物品或流体」节点，分别从 JEI 的物品页和流体页拖到右侧设置槽，再拖到选择面板右上角的槽。确认注册名、图标和保存后重开时的选择一致。
2. 在两种 GUI 缩放下重复操作，再分别从背包和全局目录选取。编辑草稿后按运行、暂停和预演，确认草稿和撤销历史仍在。切换方案时第一次点击应提示，确认切换后才换图。
3. 用指示器检查大厅和分体中心的屏幕切页与任务切换。装有 FTB Teams 的多玩家组合验证同队可查看、非站主不能发布，以及退队后撤销查看权限。
4. 用信号网络巡检器选中遥测主控，检查受控仓、公开仓、扩展、接线端子和信号处理器的框线和指向标签。切换图层，给扩展断电并拆掉一个已绑定端点，分别检查离线和失效颜色。
