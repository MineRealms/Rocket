# Rocket 多版本工程

文明附属的高级工单、施工、格雷教学、月球随航与旧存档兼容已继续移植。实现范围、服务端测试和客户端待验收项见[文明附属续修报告](../docs/audit/1.21/18-civilization-parity.md)。这不代表 IA 主模组全部功能已与 Forge 对齐。

货运、遥测和工作流的搭建、测试与覆盖范围见[核心玩法联测](../docs/audit/1.21/17-logistics.md)。NeoForge 的两个独立附属由 `addons` 工程构建。编译前将 TC4R、Astral Sorcery、AE2 和 JEI 的 NeoForge 开发依赖放入仓库根目录的 `.local-cache/neoforge-1.21.1-official/mods`，文件名匹配 `thaumcraft-neoforge-*.jar`、`AstralSorcery-*.jar`、`appliedenergistics2-*.jar` 和 `jei-*-neoforge-*.jar`。本次使用 AE2 19.2.20 与 JEI 19.76.1.484。

在此目录用 JDK 21 启动 Gradle。Stonecutter 0.9.8 的活动节点为 `1.21.1-neoforge`。

```powershell
.\gradlew.bat :1.20.1-forge:assemble :1.21.1-neoforge:build --max-workers=1
.\gradlew.bat -p addons build --max-workers=1
.\gradlew.bat :1.21.1-neoforge:verifyFlight
```

* Forge 节点由 [forge.gradle](forge.gradle) 调用 `../forge/` 的 ForgeGradle 工程执行完整构建，产物在 `../forge/build/libs`。需要旧版 libs。可设置 `JAVA8_HOME`、`JAVA17_HOME`、`JAVA25_HOME`，分别供重映射、编译和 Forge 构建工具使用。
* NeoForge 节点输出到 `versions/1.21.1-neoforge/build/libs`。使用 NeoForge 21.1.262 和 GTCEu 7.5.2。开发联测使用[锁定依赖](../docs/audit/1.21/README.md)。基础和可选的服务端／客户端扩展可在空目录独立准备并离线核验。[制品来源与校验](../docs/audit/1.21/13-local-ports.md)运行时不需要单独放置 Hipparchus。
* 两端直接读取 [common/src](../common/src/) 中的共用 Java、资源和测试。天体、远征、飞行、站点、电梯、白板与行星工业的共享实现可在这里修改。NeoForge 编译时转换 `VesselMachines.java` 中的 GTCEu 包名。平台注册、实体、存档、配方和 Mixin 由各加载器适配。

输入 `/ia` 查看当前可用指令。参阅[玩家指令和 OP 指令](../docs/commands.md)。

## 1.21.1 操作路径

请用独立存档测试。文明附属可读取旧 `WorkOrder`、库存保留量和缺少 `NeoForgeData` 的结构实体数据，具体规则见续修报告。当前没有完整 Forge 世界、任务证明或玩家资格的跨加载器转换器。

1. 在主世界完成地面试车、组装和加注。P-01、L-10、C-20 分别使用 LP-0、LP-1、LP-2。用套件右键发射台顶面，再从地面控制中心选择试飞、载人或卸回。塔上方必须畅通。GT 机器和配方见游戏配方查看器，基础结构规则见 [GroundSystems](src/main/java/cn/minerealms/ImmersiveAstra/ground/GroundSystems.java)。
2. 本人回收 P-01，分析飞行数据后进入 L-10。常规轨道任务解锁个人轨道进度。神秘与星辉推进各有 EV、IV 两档。本人回收两种 IV 型 L-10 的无人入轨任务后，可从主世界乘已充能的专用折跃艇穿过传送门。前往亚尔夫海姆需要神秘、星辉、植物魔法与 Pollution，且亚尔夫海姆不开放空间站建设。[折跃艇制造与返航](../docs/alfheim-gate.md)
3. C-20 先签发真空证书，完成无人试飞并回收，再签载人证书，准备生命保障。载人入轨后可用站点核心部署 S-0。地球轨道可在座舱或对接舱中心附近用 `/ia flight return` 返航。
4. `/ia station directory` 管理多座站，支持中文重命名。用 `/ia station list` 查 UUID，`/ia station <UUID> select` 切换目的地，`/ia station home` 结束访问。`/ia station` 查看站况。用 `/ia station grant`、`revoke` 管理访客、乘员、工程和货运权限。FTB Teams 可用时可启用 `/ia station team on`。站体需要供电、氧气和完好的气密结构。舱段按主干、工坊、轨道加工和上下甲板逐步扩建。
5. 工业翼完成后，手持转移级执行 `/ia station commission`，用生命保障补给筒执行 `/ia station supply`。通过站内流体接口输入 120,000 mB 轻燃油、煤油或 RP-1 中的一种，以及 216,000 mB 液氧。用 `/ia station moon` 和 `/ia station earth` 调轨。站体保留在太空维度，轨道状态决定视野、日照和对接条件。
6. 到达月球轨道后部署着陆器。月面操作使用 `/ia lunar status`、`exit`、`board`、`sample` 和 `return`。回收着陆器后才能调动母站。C-20 须等母站返回地球轨道后再离站。
7. EV 工坊开放轨道观测台和要素实验室。观测台要能透过站窗观测，日照可见比例至少 25%。使用 1,000 mB 星辉液或含有 8 单位魔力要素的 TC4R 罐。LuV 真空舱就绪时星辉电池产量翻倍，要素需求降为 4，单次耗电从 4,000 EU 降到 2,000 EU。

组装机生产储箱板、遥测外壳时，分别选择电路 18、19。轨道组装机生产校准导轨用电路 1，承载环不加电路。这样 GT 能区分使用同类材料的配方。

## 验证

`check` 包含 `verifyFlight`、`verifyHeavy`、`verifyCelestial` 和 `verifyModelTextures`。完整联测说明、覆盖边界和截图见[第二阶段记录](../docs/audit/1.21/15-rocket.md)。

`probe/FlightProbe.java` 仅用于 GCYR 开发服。将该目录追加到 GCYR 的 Java 编译源，将 Rocket JAR 加入 compileOnly 与 localRuntime，并保留 GTCEu 与 LDLib 的编译类路径。探针会改变地形、使用测试玩家并加速任务，只能用于全新的一次性存档。探针不打入发行包。运行结束后用 `py -3 probe/audit.py <服务器日志路径>` 检查静态资源映射和关键测试标记。

单独测电梯客运时，给开发服 JVM 添加 `-Dastra.elevatorProbe=true`。在另一份全新存档中运行，确认日志出现 `ASTRA_CABIN_RECONNECT_OK`、`ASTRA_CABIN_LOST_OK`、四条 `ASTRA_CABIN_OK` 和 `ASTRA_PROBE_PASS elevator`。该探针使用服务端模拟乘员，预置重型施工完成记录，实际组装 GT 结构和动力井。单测物流与信号时改用 `-Dastra.liftFreightProbe=true`，检查 `ASTRA_LIFT_SIGNAL_OK`、`ASTRA_LIFT_FREIGHT_OK` 和 `ASTRA_PROBE_PASS elevator freight`。运行综合探针时去掉这两个参数。

综合探针会建立多个私站，验证生存模式远征、短驳和电梯。远征依次核对未充电拒绝、取消退费、落地扣费与原站返航。短驳用各阶段的序列化数据重建运单与泊位，验算部分收货、退货以及 F1、H1 的流体收支。此过程不会实际杀掉服务器进程。

在 GCYR 的测试运行配置里可单独设置一个 JVM 参数，每轮使用不同的空目录。

- `-Dastra.crewProbe=true` 跑 C-20 双人跨维度、行李和出口。
- `-Dastra.shuttleProbe=true` 跑站际短驳和工作流。
- 不设置以上参数则跑完整流程。FTB Teams、FTB Library 和 Architectury 同时加入测试服的 `localRuntime` 后，完整流程额外调用 FTB 的建队、邀请、换届和退出接口。缺少 FTB Teams 时仅校验个人授权。测试用依赖不需要随 IA 发行。
