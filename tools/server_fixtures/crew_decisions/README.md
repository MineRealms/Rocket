# 第二十阶段专用 GameTest

使用独立的 Forge 测试实例，发行包不包含这里的测试类。每次换一个新的实例名。在仓库的 `forge` 目录运行以下命令。

```powershell
.\gradlew.bat --no-daemon --no-configuration-cache --max-workers=2 :astra-civilization:runGameTestServer -I ../tools/server_fixtures/crew_decisions/forge.gradle -PgameTestInstance=decision01 -PdevThief=false -PdevShaders=false -PdevBundledMods=true
```

- `DecisionDrill` 覆盖封仓误报、玩家直接补货、地板临时缺失、换样重放、跨规则反向运输、在方块已加载但实体索引尚不可见的区块中接单并取消、连续 48 次建队派单、夜间住所评价、借料与拒绝、失败冷却。教学测试使用服务端箱子菜单事件，真实物品从演示者背包转移。
- `OrderContinuity` 覆盖双库、绕行、开路、在途补货和重载、撤权恢复、常备与一次单。断言逐刻核对库存和实际携货。
- 指令下发走服务器命令分发器。记录故障时保留种子、批次、`Dispatch failed` 诊断和前后 20 行日志。
- [多人服验证](../alien_load/README.md)另测月球居民跨任务协助、读档和性能。勿在玩家世界运行任何测试夹具。
