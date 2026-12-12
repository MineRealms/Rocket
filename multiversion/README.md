# Rocket 多版本工程

Stonecutter 0.9.8 管理两个节点。在此目录用 JDK 21 启动 Gradle。

```powershell
.\gradlew.bat :1.20.1-forge:assemble :1.21.1-neoforge:build --max-workers=1
.\gradlew.bat :1.21.1-neoforge:verifyFlight
```

* Forge 节点委托原 MDK 执行完整 build，产物仍在 `../forge-1.20.1-47.4.29-mdk/build/libs`。需要旧版 libs。可设置 JAVA8_HOME、JAVA17_HOME、JAVA25_HOME，分别供重映射、编译和 Forge 构建工具使用。
* NeoForge 节点输出到 `versions/1.21.1-neoforge/build/libs`。使用 NeoForge 21.1.262 和 GTCEu 7.5.2。开发联测使用 [锁定依赖](../docs/audit/1.21/README.md)。运行时不需要单独放置 Hipparchus。
* 飞行计算、载具和推进参数由 Gradle 从 MDK 源码同步。编辑原文件即可，两边使用同一套物理算法。平台注册、实体、存档、配方和 Mixin 分开实现。

## 1.21.1 无人飞行

1. GT 大型化学反应釜处理地面试验件，取得证书。组装 P-01 并预加注。
2. 在主世界右键坚固方块顶面，保持上方 3 × 3 空域畅通。发射后等待返回，原发射人右键回收飞行数据。
3. 激光雕刻机分析数据后组装 L-10。回收常规轨道任务取得个人轨道进度与轨道数据。
4. 对应模组加载后，使用神秘或星辉引擎与推进剂预加注。两条路线各有 EV、IV 两档。只有本人回收两类 IV 任务才满足亚尔夫海姆航权要求。导航器需要同时加载神秘、星辉、植物魔法和 Pollution。
5. 模拟每步 50 ms，正常服务器每 tick 推进 20 步。主世界和太空在模拟高度 100 km 处交接。时间加速只用于无人任务。

当前 NeoForge 的发射入口为直接使用套件。原 LP 发射台、多方块控制室、载人和 C-20 物流、空间站、文明与 NPC 等仍由 Forge 版提供。请使用独立存档，不要直接升级现有世界。

## 验证

`verifyFlight` 检查六条航线的能耗、两次边界存取、轨道和着陆。另有 `probe/FlightProbe.java` 供带完整联动模组的 GCYR 开发服使用。它会修改测试世界、加速实体并授予测试玩家航权，只应在全新一次性存档中通过 GCYR 的 compileJava 追加此源码目录，并将 Rocket JAR 加入 compileOnly 和 localRuntime。探针不打入发行包。
