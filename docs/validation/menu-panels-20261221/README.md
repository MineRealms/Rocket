# 远征航图与火星交易所界面

日期：2026-12-21。范围为远征航图、火星交易所公箱和金库。

## 改动

- 航图改为独立导航面板：15 条航线、名称或电压筛选、滚轮和方向键选择、推进器与往返燃料、环境防护和出发条件。
- 实体接驳艇、驾驶台、雷达扫描、返回母站保留为独立操作。接驳艇报价保留在按钮提示中。
- 交易柜与金库共用专用库存面板，各保留原来的 9 格持久化库存，改为 3×3 排列；公共库存和许可状态分别显示。
- 玩家库存、快捷移动、原有交易所警报规则均保留。没有更换物品、方块或存档 ID。
- 新菜单 ID：`immersiveastra:expedition_chart`、`immersiveastra:exchange_storage`。

## 权限与同步

航图不创建任何预览物品槽。服务器每 10 tick 刷新可用性，点击时立即复核，并交回现有远征流程执行最终航行检查。客户端显示的状态不能授予出发权限。

交易所菜单直接绑定原来的站点库存；服务端检查玩家身份、存活状态、维度、六格距离、原终端与中枢，以及金库通行许可。撤权、终端替换或关闭后禁止物品操作。

## 验证

Forge 1.20.1 / 47.4.29，包含 GCYR、TaCZ、JEI、Oculus 1.8.0 和 Embeddium 0.3.31 的独立客户端实例。

| 项目 | 状态 |
| --- | --- |
| Forge 完整 `assemble` | 通过 |
| 无界面专服：航图权限、非法动作、打开快照和报价往返 | 通过 |
| 无界面专服：库存双向快捷移动、撤权、替换终端、关闭 | 通过 |
| 客户端航图打开、Pluto 筛选、滚轮边界、雷达按钮通信 | 通过 |
| 客户端交易柜与金库打开、实际物品显示 | 通过 |
| RocketFlow 三种界面截图 | 已检查 |
| 普通渲染金库截图 | 已检查 |
| 最终航图报价、GUI 缩放 2 / 3、普通渲染对照 | 通过 |
| NeoForge 1.21.1 主工程 `build` | 通过，含 `check`；另行编译开发服航图探针 |
| NeoForge 1.21.1 无界面专服 | 15/15 条远征航线落地并返回原站，含土星环按钮出发 |
| NeoForge 1.21.1 单人客户端 | 在下述 GCYR 兼容环境中，使用航图按钮完成地球轨道母站与火星的往返 |

第一次专服夹具失败是因为先放中枢后，区域保护拦截了终端的放置。夹具现使用已有测试采用的区块写入 API 布置和清理终端。没有削弱生产环境的区域保护或菜单权限校验。

### NeoForge 1.21.1 航图复测

首次构建缺少本地联动依赖。按[基础锁](../../audit/1.21/neoforge-1.21.1.lock.json)补齐并校验 14 个包后，使用 JDK 21、NeoForge 21.1.262、KubeJS 2101.7.2-build.382 构建。未改发布依赖。火星交易所只存在于 Forge。

1. 从仓库根目录运行 `python tools/prepare_neo_mods.py --profile base --tc-zip <锁定的 20795-v2 压缩包>`，再用 `--profile base --check` 核验。运行 `python tools/verify_outer_worlds.py`，检查 55 个 JSON、15 条航线及探针预期。
2. 在 `neoforge/` 执行 `.\gradlew.bat :1.21.1-neoforge:build --offline --max-workers=2 --no-configuration-cache --console=plain`（Gradle 依赖已缓存）。成品 `immersiveastra-neoforge-1.0.0-1.21.1-alpha.1.jar` 的 SHA-256 为 `e5fdc4f3886fd5d8672defff8a85f4820990808e202b565f77b2242e9613f54b`。已核对航图类、中英文各 106 个航图及远征翻译键，并确认探针不在成品中。
3. [GCYR 开发服](../../../neoforge/README.md#验证)使用公开 `multiversion` 提交 `66f847348891975a1ef72abfe264d71aa77579e4`。历史本地提交 `59856bc` 无法从远端取得。在临时检出中对齐上述 NeoForge 和 KubeJS 版本，使用 `tools/neo-mods.init.gradle` 和基础依赖组。专服加载 47,633 条配方，GCYR 提供 14 项绑定。日志另有 LowDragLib 和 RuntimeDistCleaner 的客户端类扫描报错，未阻止专服启动或本次航行。
4. 在一次性世界的 `gcyr:overworld_orbit` 用站点核心和 S-0 套件搭建母站，确认 GT 主干成型。用无网络对端的 `ServerPlayer` 单独运行 [ExpeditionProbe](../../../neoforge/probe/ExpeditionProbe.java)，测试阶段使用生存模式和权限 0。检查 `/ia expedition` 打开的无槽位菜单、15 条航线的维度、等级、推进器、工质、时间及防护要求；在母站拒绝无票返航和仅带火星补给的土星环出发。
5. 备齐物资后，土星环通过菜单按钮出发，抵达 Y=124 并确认返航按钮可用。其余 14 条航线用指令出发。每条均验证出发前置、取消不扣费、抵达扣费、移除航图和转移级后用 `/ia expedition return` 返回原站。按顺序核对 15 对落地及返回标记、`ASTRA_SURVIVAL_GATES_OK`、`CHART_PROBE_PASS ticks=7684`。执行 `stop` 后全部维度已保存，进程退出码 0。此次只运行远征专项，未重跑整套 `FlightProbe`。

**客户端复现条件。** 上述 GCYR 提交的 `black_hole.vsh` 仍调用三参数的 `fog_distance`。首次启动在注册着色器时失败，关闭窗口后 Gradle 仍返回成功。第二次启动仅在 GCYR 临时检出的 `src/neoforge/resources/assets/gcyr/shaders/core/black_hole.vsh` 覆盖同名通用资源，将 `fog_distance(ModelViewMat, Position, FogShape)` 改为 1.21.1 使用的 `fog_distance(Position, FogShape)`。此修正未打入 ROCKET 成品，也未提交至 GCYR 上游。

在专服世界副本中用创造模式测试，中文、1280×800、GUI 缩放 2、普通渲染。右键航图仪，选择火星并点击「确认航线」，8 秒后从 `gcyr:overworld_orbit` 进入 `gcyr:mars`，落点为 `(0.5, 159, 0.5)`。再次右键，确认出发按钮禁用、返航按钮启用。点击「返回母站」，5 秒后回到出发位置 `(73744.5, 144, 36880.5)`。两次菜单均为 0 个槽位。退出时已保存全部维度。此轮客户端未测 RocketFlow；生存模式消耗由专服测试覆盖。

实机截图：[母站出发](atlas-station-neoforge.png) · [火星落地](mars-surface-neoforge.png) · [火星返航](atlas-return-neoforge.png)

本地日志位于 `.local-cache/neoforge-1.21.1-official/`：`menu-build.log`、`probe-compile.log`、`chart-server-1.log`、`chart-client-1.log`（首次失败）和 `chart-client-2.log`（往返成功）。

## Forge 1.20.1 证据与复现

- 服务端入口：`forge/gradle/menu-test.gradle`，仅运行 `iamenu` 下两项回归；退出时清理测试 class 与资源。
- 本地构建日志：`.local-cache/play-belt-20261220/gui-forge-build-final.log`。
- 通过的专服日志：`.local-cache/play-belt-20261220/gui-menu-gametest-pass.log`。
- 最终专服复跑日志：`.local-cache/play-belt-20261220/gui-menu-gametest-release.log`。
- 本目录保存实机截图，不提交存档、日志或调试令牌。

最终专服两项必需测试全部通过，正常保存全部维度并退出，`BUILD SUCCESSFUL`。测试夹具不进入成品 JAR。

成品：`forge/build/libs/immersiveastra-1.0.0.jar`；SHA-256：`4d3acd2697b5c18302cf627bcfc78e8ead7c1f89ddb3b52840e66074ac243112`。

已移除临时火星夹具和站点索引，玩家已恢复至原小行星主带位置，GUI 缩放恢复为 2，RocketFlow 已重新启用。

### 实机截图

![远征航图](atlas-rocketflow.png)

![较大 GUI 缩放](atlas-compact-rocketflow.png)

![交易柜](exchange-desk-rocketflow.png)

![金库](exchange-vault-rocketflow.png)

普通渲染对照：`atlas-vanilla.png`、`exchange-vault-vanilla.png`。

专服回归命令，在 `forge/` 运行：

```powershell
.\gradlew.bat -I gradle/menu-test.gradle :runGameTestServer -PdevShaders=false --max-workers=2 --no-configuration-cache --console=plain
```

实机入口：右键轨道航图或执行 `/ia expedition`；在火星交易所右键公箱或有通行许可时右键金库。
