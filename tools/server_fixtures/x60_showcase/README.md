# X-60 双梯演示存档

这是 Forge 1.20.1 的本地单人演示。演示命令只编进挂载 `showcase.init.gradle` 的开发客户端。启用局域网联机后演示操作失效。

先运行相邻目录 `orbital_freight/run.ps1` 的 `elevatorcrew` 阶段。等服务端正常停机，确认日志出现 `ASTRA_ELEVATOR_CREW PASS`。选一个空的预览目录，将 `elevatorcrew/world` 复制为预览目录下的 `saves/X60`，把 `elevatorcrew/config/gtceu.yaml` 复制到 `config/gtceu.yaml`，保留高压等级。不要覆盖自己的存档。

在已配置好 JDK 和依赖的 Forge 目录运行以下命令，把 `$preview` 换成预览目录的绝对路径。

```powershell
.\gradlew.bat --no-configuration-cache --no-build-cache -PdevShaders=false -PquickPlay=X60 -I ..\tools\server_fixtures\x60_showcase\showcase.init.gradle "-Dastra.showcase.dir=$preview" :runClient
```

进入世界后输入 `/x60`，点普通梯或重型梯，等主控加载后选“调度面板”。普通梯可选 01 客舱，重型梯使用 07 客舱和 08 货舱的 Mk1 动力井。`/x60 ride` 会自动选能运行的客舱。按 R 发车，到站再按 R 出舱。回程点聊天消息或在原栈桥输入 `/astra elevator board`。重型井缺电时可在预览世界用 `/x60 recharge` 充电。

`/x60 overview` 和 `/x60 tower` 是地面观景位。地面切换观察位置只能在离舱后使用。跨维度行程、预约、回收电能、扣费和调度均使用模组的正常逻辑。

仅在此单人预览中，可向预览目录下的 `view.txt` 写入一个菜单操作名，或写入 `snap_名称` 让客户端拍摄画面。文件名使用小写英文字母、数字与下划线。`snap_clean_名称` 会为截图隐藏一帧 HUD。图片保存在预览目录的 `screenshots` 下。
