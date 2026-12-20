# 订单跨进程回归

在 Forge 开发整合包启用 Bandfolk、GTCEu 和 Immersive Astra 并确认 Gradle 能启动 GameTest 服。切到 `forge` 目录，把下面的命令执行两次。每一对运行用一个新的 `crewRestart` 名字，测试地图独立保存在 `build/crew-restart/<名字>/orders`。

```powershell
.\gradlew.bat --no-configuration-cache --max-workers=2 -I ../tools/server_fixtures/bandfolk_orders/forge.gradle -PcrewRestart=case01 :runGameTestServer
```

第一次运行在 14 根铜线基础上投 1 锭铜，另一名伙计领取 1 件工具。看到 `ORDER_STOP` 和正常保存关服再运行第二次。第二次必须看到 `ORDER_RESTART_OK`，两次打印的工人 UUID 相同。剩余 3 锭铜、1 件工具、总货 16 根线、批次 1、待收 0。夹具只在第一次暂停 AI、断电，第二次恢复 AI 和供电。

同一个重启夹具还要核对协办携货。第一次看到 `GROUP_STOP`，记录订单编号和携货者 UUID，背包有 16 个绿宝石、来源箱余 1 个。第二次看到 `GROUP_RESTART_OK`，两个编号保持一致，交付箱有 16 个，来源箱仍余 1 个，协作箱和运输背包清空。第四阶段还检查了关服前后搬运人保存的路线记录，主办在交付后能记住这位同伴的搬运表现。成功行末尾应有 `learned=true`。

常规订单测试在 Bandfolk 的 `CrewOrderTests`，协作测试在 `WorkshopTests`。含可选模组的场景在依赖缺失时跳过。联合场景用测试玩家执行命令并实际挂载和转移实体，飞行阶段由夹具设置，未覆盖真实玩家操作航线与对接界面。只在测试地图运行，测试会改造场地。

打正式包时去掉 `-I`，避免将重启夹具打包。
