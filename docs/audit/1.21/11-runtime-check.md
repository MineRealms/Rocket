# 1.21.1 开发服复核  ·  2026-12-12

在 [GCYR 66f8473](https://github.com/MineRealms/GCYR/tree/66f847348891975a1ef72abfe264d71aa77579e4) 的 NeoForge 21.1.259 节点上，使用 Java 21 加载[锁定的 12 个补充包](neoforge-1.21.1.lock.json)。Rocket 本体仍为 Forge 1.20.1，其 28 个原始 JAR 已按 bundle.json 核对长度及 SHA-256。详见[依赖矩阵](10-version-matrix.md)。

## 植物魔法选型

| 实际检查的 JAR | 方块状态 JSON | 物品模型 JSON | 配方 JSON |
|---|---:|---:|---:|
| 1.20.1 Forge 456（保留） | 678 | 895 | 1302 |
| [官方 NeoForge 457-20261116.071116-33](https://maven.blamejared.com/vazkii/botania/botania-neoforge-1.21.1/457-SNAPSHOT/) | 880 | 1102 | 1436 |
| [非官方 Revived 3.0.3](https://www.curseforge.com/minecraft/mc-mods/botania-revived/files/10204715)（采用） | 942 | 1270 | 1768 |

统计 `assets/botania/blockstates/`、`assets/botania/models/item/` 与 `data/botania/recipe/` 下的 JSON，旧版用 `recipes/`。文件数量包含变体和条件配方，只反映这三份样本的资源规模。Revived 还默认启用 [Botania Extras、Exploration、Creative Crafting、Asgard](https://www.curseforge.com/minecraft/mc-mods/botania-revived)，其中 Exploration 含 6 组共 28 个结构模板。保留 `modules.skybox` 关闭，避免覆盖行星天空。官方快照要求 NeoForge 21.1.262 以上，当前基线无法直接加载。

Revived 沿用 `botania` ID，Java 包变为 `velrondevs.botania`，不能与官方版共装。Rocket 当前通过 ArcaneContent 检查模组加载状态，无直接 Botania API 导入。Revived 需要 Patchouli，已将 GCYR 开发环境的 Jade 15.10.3 替换成符合下限的 15.10.6。该替换仅随初始化脚本生效。

## 缺口及判据

- **缺失**　[Pollution](https://github.com/MineRealms/Pollution-Unofficial-1.20.1) 仅核到 1.20.1。仍缺 `pollution:alfheim`、impuremana、相关要素与推进剂。Asgard 不提供该维度，保留双模组门禁。
- **版本冲突**　[TC4R 20795 v2](https://github.com/thaumcraft-port/thaumcraft-4r/releases/tag/build-20795-20261208T094117Z-320a8a) 附带三个 20793 附属。污秽魔法可用。禁忌魔法与神秘工匠在安装植物魔法时要求 `[456-SNAPSHOT,)`，NeoForge 实际拒绝 3.0.3。[旧版 20759](https://github.com/thaumcraft-port/thaumcraft-addons/releases/tag/v2026.10.14) 也有该限制。20793 两包分别有 12 和 1 个 class 引用 `vazkii/botania`，须迁移 API 并复测，不能仅改版本范围。
- **有源码，未联测**　AssimpLoader、GTNN、GTCA 均有 1.21.1 节点。GTNN 需 KotlinForForge，另核对 Architectury。GTCA 的 GTNN 运行依赖可选。两项 GT 附属需先对齐 GCYR 的 GT 7.5.2-20260226.183513-2，避免浮动快照改变包名。Rocket 旧 GT 范围 `[7.5.3,8)` 也不能原样复制。
- **客户端候选**　以 Iris 1.8.14-beta.1 和 Sodium 0.8.13 评估替代 Oculus 和 Embeddium。AssimpLoader 原开发组合的 Sodium 0.6.13 低于 Revived 要求。光影、渲染与 GUI 未测。
- **已补依赖**　[星辉 2.0.3](https://www.curseforge.com/minecraft/mc-mods/astral-sorcery/files/9281073) 需要 [ObserverLib 1.10.3](https://www.curseforge.com/minecraft/mc-mods/observerlib/files/8726128) 和 Curios 9.5.1，未要求 Gander。JEI 配 mezz_config，AE2 配 GuideME。

## 复现

在 Rocket 根目录运行以下 PowerShell。将 TC4R 发布压缩包放在当前目录，并把 GCYR 路径改为本机已配置的 multiversion 开发仓库。下载脚本直连并校验 SHA-256，锁文件只覆盖补充包，基础依赖由 GCYR 提供。

```powershell
py -3 tools/prepare_neo_mods.py --tc-zip ./1.21.1-neoforge-20795-v2.zip
py -3 tools/prepare_neo_mods.py --check
$init = (Resolve-Path ./tools/neo-mods.init.gradle).Path
$mods = (Resolve-Path ./.local-cache/neoforge-1.21.1/mods).Path
Push-Location ../GCYR
try {
    ./gradlew.bat -I $init "-PastraNeoMods=$mods" :1.21.1-neoforge:runServer
} finally {
    Pop-Location
}
```

用独立测试世界，检查服务端是否进入 `Done`。全附属组合曾在 Gradle 成功退出时出现加载失败。排除两个冲突包后，本次记录为 `Done (13.734s)`，能放置 `botania:mana_pool`、`botania:runic_altar` 和 `gcyr:rocket_scanner`，强制加载 `gcyr:luna` 区块并正常存盘退出。基础环境已有的 LowDragLib 和 RuntimeDistCleaner 客户端类扫描报错仍存在。此测试未覆盖完整进度、Rocket 移植或客户端。
