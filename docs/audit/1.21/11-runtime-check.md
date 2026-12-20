# 1.21.1 开发服复核  ·  2026-12-12

使用 GCYR multiversion 本地提交 `59856bc`、NeoForge 21.1.262、KubeJS 2101.7.2-build.382、Rhino 2101.2.7-build.85 和 Java 21 加载[锁定的 14 个补充包](neoforge-1.21.1.lock.json)。Rocket 本体仍为 Forge 1.20.1，其 28 个原始 JAR 已按 bundle.json 核对长度及 SHA-256。详见[依赖矩阵](10-version-matrix.md)。

## 植物魔法选型

| 实际检查的 JAR | 方块状态 JSON | 物品模型 JSON | 配方 JSON |
|---|---:|---:|---:|
| 1.20.1 Forge 456（保留） | 678 | 895 | 1302 |
| [官方 NeoForge 457-20261116.071116-33](https://maven.blamejared.com/vazkii/botania/botania-neoforge-1.21.1/457-SNAPSHOT/)（采用） | 880 | 1102 | 1436 |
| [非官方 Revived 3.0.3](https://www.curseforge.com/minecraft/mc-mods/botania-revived/files/10204715) | 942 | 1270 | 1768 |

统计 `assets/botania/blockstates/`、`assets/botania/models/item/` 与 `data/botania/recipe/` 下的 JSON，旧版用 `recipes/`。文件数量包含变体和条件配方，只反映这三份样本的资源规模。本组合选择官方快照，保留 `vazkii.botania` API，配套 Patchouli 93 和 Curios 9.5.1。锁定 11 月 16 日的时间戳制品，不跟随浮动快照。12 月 6 日的[上游提交](https://github.com/VazkiiMods/Botania/commit/d81bb8fb)明确禁止 KubeJS 381 及更早版本，该限制尚未写入本次快照的元数据，开发环境提前升级到 382。

[TC4R 20795 v2](https://github.com/thaumcraft-port/thaumcraft-4r/releases/tag/build-20795-20261208T094117Z-320a8a) 附带的禁忌魔法、污秽魔法、神秘工匠均为 20793。禁忌魔法和神秘工匠在安装植物魔法时要求 `[456-SNAPSHOT,)`，官方 457 满足要求。已从当前组合去掉 Revived，旧缓存留在独立目录。不要共装两个同 ID 的实现，也不要直接用旧整合包存档测试。

## 当时基础组合的缺口及判据

扩展组合后来加入 Pollution、AssimpLoader、GTNN 和 GTCA，见[后续联测](13-local-ports.md)。此处以 14 个补充包的基础组合为准。

- **缺失**　[Pollution](https://github.com/MineRealms/Pollution-Unofficial-1.20.1) 仅核到 1.20.1。仍缺 `pollution:alfheim`、impuremana、相关要素与推进剂。保留双模组门禁。
- **有源码，未联测**　AssimpLoader、GTNN、GTCA 均有 1.21.1 节点。GTNN 需 KotlinForForge，另核对 Architectury。GTCA 的 GTNN 运行依赖可选。两项 GT 附属需先对齐 GCYR 的 GT 7.5.2-20260226.183513-2，避免浮动快照改变包名。Rocket 旧 GT 范围 `[7.5.3,8)` 也不能原样复制。
- **客户端候选**　以 Iris 1.8.14-beta.1 和 Sodium 0.8.13 评估替代 Oculus 和 Embeddium。光影、渲染与 GUI 未测。
- **已补依赖**　[星辉 2.0.3](https://www.curseforge.com/minecraft/mc-mods/astral-sorcery/files/9281073) 需要 [ObserverLib 1.10.3](https://www.curseforge.com/minecraft/mc-mods/observerlib/files/8726128) 和 Curios 9.5.1，未要求 Gander。JEI 配 mezz_config，AE2 配 GuideME。

## 复现

在 Rocket 根目录运行以下 PowerShell。将 TC4R 发布压缩包放在当前目录，并把 GCYR 路径改为本机已配置的 multiversion 开发仓库。下载脚本直连并校验 SHA-256，锁文件只覆盖补充包，基础依赖由 GCYR 提供。

```powershell
py -3 tools/prepare_neo_mods.py --tc-zip ./1.21.1-neoforge-20795-v2.zip
py -3 tools/prepare_neo_mods.py --check
$init = (Resolve-Path ./tools/neo-mods.init.gradle).Path
$mods = (Resolve-Path ./.local-cache/neoforge-1.21.1-official/mods).Path
Push-Location ../GCYR
try {
    ./gradlew.bat -I $init "-PastraNeoMods=$mods" :1.21.1-neoforge:runServer
} finally {
    Pop-Location
}
```

## 实测结果

测试使用独立世界，绑定 `127.0.0.1` 随机端口。要复查脚本事件，在该测试实例的 `kubejs/server_scripts/integration.js` 放入以下脚本，再启动服务端并执行 `reload`。

```js
ServerEvents.recipes(event => {
  const ids = ['botania:mana_pool','botania:runic_altar','thaumcraft:arcane_worktable','forbidden_magic:arcane_cake','tainted_magic:lumos','thaumictinkerer:smokey_quartz_block','gcyr:rocket_scanner']
  ids.forEach(id => {
    if (!Item.exists(id)) throw new Error('Item lookup failed: ' + id)
  })
  console.info('ASTRA_REGISTRY_OK ' + ids.join(','))
})
```

- 首次探测发现 `thaumictinkerer:aspect_analyzer` 有模型但未通过物品查询，未将其计为可用物品。改用注册表中的烟晶方块复测。
- 锁定组合在测试世界重启时出现 `Done (8.495s)`。启动及重载各打印一次 `ASTRA_REGISTRY_OK`，并出现 `Reloaded with no KubeJS errors!`。
- 依次执行 `setblock` 和 `execute if block`，七个方块全部回读成功。另执行 `execute in gcyr:luna run forceload add 0 0`，正常存盘停服。
- 基础环境仍有 LowDragLib 和 RuntimeDistCleaner 的客户端类扫描报错。客户端物品渲染见第 13 组。未验证完整魔法进度、所有跨模组配方或 Rocket 本体移植。

### 重载对照

| 相同 GCYR、NeoForge、KubeJS | GTCEu 重复战利品表错误 | KubeJS 重载错误 | 全维度存盘 |
|---|---:|---:|---|
| 去掉全部 14 个补充包 | 4,605 | 0 | 成功 |
| 官方 Botania 全组合 | 4,613 | 0 | 成功 |

对照组的 4,605 个 ID 均出现在全组合。多出的 8 个全部为 GTCEu 的 ME 输入输出、库存输入和样板缓存设备。GTCEu 的 `GTDynamicDataPack` 在资源已存在时记录错误并继续写入。此次未修改 GTCEu，也未逐项核验掉落。不能据此认定热重载完全正常。禁忌魔法的 `botania_flowers` 数据包在启动和重载时均进入加载列表。

GCYR 的 :1.21.1-neoforge:assemble 成功，已核对 JAR 完整性和 NeoForge 元数据。完整 build 在 spotlessJava 的 FormatterStepSerializationRoundtrip.writeObject 失败。test 为 NO-SOURCE，本次依据来自实际服务端测试。
