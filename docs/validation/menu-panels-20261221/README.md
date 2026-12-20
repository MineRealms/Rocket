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
| NeoForge 1.21.1 完整构建与实机 | 未通过验证，见下文 |

第一次专服夹具失败是因为先放中枢后，区域保护拦截了终端的放置。夹具现使用已有测试采用的区块写入 API 布置和清理终端。没有削弱生产环境的区域保护或菜单权限校验。

NeoForge 已接入共用航图和资源。当前默认构建所引用的本地附属 JAR 目录不存在；临时补上缓存中的 AE2 / JEI 后，仍缺少 TC4R 与 Astral Sorcery API。此次没有修改这些已有联动或把 NeoForge 标为通过。火星交易所目前仅存在于 Forge，本轮没有扩展其平台范围。

## 证据与复现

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
