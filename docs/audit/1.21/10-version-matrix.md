# 第 10 组：1.21 版本矩阵核验（硬事实与证据）

- 审计对象：`forge-1.20.1-47.4.29-mdk/libs/bundle.json`（28 个 JAR，权威清单）+ 任务附列的 6 个库
- 核验日期：2026-12-12
- 核验方式：Modrinth v2 API（`/v2/project/<slug>/version`、`/v2/search`、`/v2/tag/game_version`）+ Maven 元数据（gtceu / tterrag / blamejared）+ GitHub raw 清单 + WebSearch 兜底
- 结论定位：只回答"有没有 1.21 同等实现"，不评价 API 细节与迁移成本

## 一、总统计

| 分类 | 数量 | 说明 |
|---|---|---|
| 纳入核验的 MC 绑定条目 | 29 | bundle.json 的 27 个 MC mod + KotlinForForge（头文件清单额外项） |
| **有 1.21 同等实现** | **26** | 含 2 个"非官方/快照级"实现（Botania、Oculus） |
| **仅 1.20.1（确认查无 1.21）** | **2** | modularui、pollution |
| **未找到（公开渠道无该项目，无法核验）** | **1** | assimploader（MineRealms 私有库） |
| 纯 Java 库（不受 MC 版本约束） | 5 | mezz_config、mixinextras、EvalEx、configuration-forge、orekit |

补充口径：**"有 1.21 同等实现"不等于"1.21 能力等价"**。其中 4 项的 1.21 线明显落后或形态不同，已单独标注：

- `gtceu`：1.21.1 仅 `7.5.2-SNAPSHOT`（maven）/ `7.0.2` 正式，1.20.1 已达 `7.5.3`
- `gcyr`：1.21.1 停在 `0.2.4`（2024-09），1.20.1 到 `0.2.9`（2026-07）
- `gtnn`：1.21 仅 `1.0.8b`（2024-06），1.20.1 主线 `1.3.10`（2026-09）
- `botania`：官方 1.21 只有 maven 快照，可安装发行版需用非官方 Botania Revived

加载器格局（关键硬事实）：**26 个 1.21 实现中 22 个只提供 NeoForge**（Forge 在 1.21 已不再是事实标准）；同时覆盖 Forge 的仅 `jei`、`configuration`、`terrablender`、`rhino`、`kotlinforforge`（因它们 1.21 版本仍标注 forge 变体）；`architectury` 明确在 1.21 线**放弃 Forge**。

## 二、完整版本矩阵

| # | modId | 1.20.1 版本 | Modrinth slug / 项目 | 有 1.21 | 1.21 实现版本 | 加载器 | 最高支持 MC | 置信度 |
|---|---|---|---|---|---|---|---|---|
| 1 | ae2 | 15.4.10 | ae2 | 是 | 19.2.20 | NeoForge | 1.21.1 | 高 |
| 2 | architectury | 9.2.14 | architectury-api | 是 | 13.0.12+neoforge / +fabric | NeoForge、Fabric | 1.21.9 | 高 |
| 3 | assimploader | 1.0.0 | 无公开项目 | **未找到** | — | — | 1.20.1 | 中 |
| 4 | astralsorcery | 1.20.1.0 | astral-sorcery (CF 241721) | 是 | AstralSorcery-1.21.1-2.0.3 | NeoForge | 1.21.1 | 中 |
| 5 | botania | 1.20.1-456-FORGE | botania | 是（部分） | 1.20.1-457-SNAPSHOT（maven）/ Botania Revived 3.0.2 | NeoForge | 1.21.1 | 中 |
| 6 | configuration | 3.1.0 | configuration | 是 | 4.1.0（1.21.11）/ 3.1.1（1.21.1） | Forge、NeoForge、Fabric | 1.21.11 | 高 |
| 7 | curios | 5.14.1+1.20.1 | curios | 是 | 14.0.0+1.21.11 / 9.6.1+1.21.1 | NeoForge | 1.21.11 | 高 |
| 8 | embeddium | 0.3.31+mc1.20.1 | embeddium | 是 | 1.0.15+mc1.21.1（1.21.4 仅 beta） | NeoForge | 1.21.4 | 中 |
| 9 | forbidden_magic | 0.574-20766 | thaumcraft-addons | 是 | 0.574-1.21.1-port.0.1.0-20759 | NeoForge | 1.21.1 | 高 |
| 10 | gcyr | 0.2.9-SNAPSHOT | gcyr | 是（滞后） | mc1.21.1-0.2.4 | NeoForge | 1.21.1 | 高 |
| 11 | gtca | 2.3.0 | 本地源码项目 | 是（本地节点） | 2.3.0 NeoForge 1.21.1 节点 | NeoForge | 1.21.1 | 中 |
| 12 | gtceu | 7.5.3 | gregtechceu-modern | 是 | 7.5.2-SNAPSHOT（maven）/ 7.0.2 正式 | NeoForge | 1.21.1 | 高 |
| 13 | gtnn | 1.3.10 | gtnn | 是（弃更） | 1.0.8b | NeoForge | 1.21 | 中 |
| 14 | guideme | 20.1.14 | guideme | 是 | 21.1.22 | NeoForge | 1.21.1 | 高 |
| 15 | jade | 11.13.3+forge | jade | 是 | 15.11.0+neoforge | NeoForge、Fabric | 1.21.1 | 高 |
| 16 | jei | 15.74.0.234 | jei | 是 | 19.76.1.484 | Forge、NeoForge、Fabric | 1.21.1 | 高 |
| 17 | kubejs | 2001.6.5-build.16 | kubejs | 是 | 2101.7.2-build.381 | NeoForge | 1.21.1 | 高 |
| 18 | ldlib | 1.0.40.b | ldlib | 是 | mc1.21.1-2.2.49-neoforge | NeoForge | 1.21.1 | 高 |
| 19 | modularui | 3.3.1-SNAPSHOT | modularui | **否** | — | — | 1.20.1 | 中 |
| 20 | oculus | 1.8.0 | neoculus（分支） | 是（非官方） | NeOculus 1.21.1 | NeoForge | 1.21.1 | 中 |
| 21 | patchouli | 1.20.1-85-FORGE | patchouli | 是 | 1.21.1-93-neoforge | NeoForge、Fabric | 1.21.1 | 高 |
| 22 | pollution | 1.0.0-port | 私有移植 | **否** | — | — | 1.20.1 | 中 |
| 23 | rhino | 2001.2.3-build.10 | rhino | 是 | 2101.2.7-build.81 / 2101.2.8-build.91 | NeoForge、Forge、Fabric | 1.21.11 | 高 |
| 24 | tainted_magic | 8.1.1-20769 | thaumcraft-addons | 是 | 8.1.1-1.21.1-port.0.1.0-20759 | NeoForge | 1.21.1 | 高 |
| 25 | terrablender | 3.0.1.10 | terrablender | 是 | 21.11.0.0 | Forge、NeoForge、Fabric | 1.21.11 | 高 |
| 26 | thaumcraft | 4.2.3.5-20772 | thaumcraft-addons | 是 | 4.2.3.5-1.21.1-port.0.1.0-20759 | NeoForge | 1.21.1 | 高 |
| 27 | thaumictinkerer | 2.5-20772 | thaumcraft-addons | 是 | 2.5-1.21.1-port.0.1.0-20759 | NeoForge | 1.21.1 | 高 |
| 28 | Registrate | 1.3.11 | maven（库） | 是 | MC1.21-1.3.0+67 | —（库） | 1.21.1 | 高 |
| 29 | kotlinforforge | （dev 依赖） | kotlin-for-forge | 是 | 5.13.0 / 6.6.0 | Forge、NeoForge | 1.21.8 | 高 |
| L1 | mezz_config | JEI 内置 | — | 不适用 | — | — | 不受 MC 约束 | 高 |
| L2 | mixinextras | dev 依赖 | — | 不适用 | 0.3.x/0.4.x | — | 不受 MC 约束 | 高 |
| L3 | EvalEx | dev 依赖 | — | 不适用 | — | — | 不受 MC 约束 | 高 |
| L4 | configuration-forge | 2.2.0 | configuration | 不适用 | 见第 6 行 | — | 不受 MC 约束 | 中 |
| L5 | orekit | 12.2.1 | — | 不适用 | 12.2.1 | — | 不受 MC 约束 | 高 |

## 三、逐项证据链接

| modId | 证据 URL | 关键读数 |
|---|---|---|
| ae2 | https://modrinth.com/mod/ae2/versions?g=1.21.1 | 1.21 版本 53 条，最新 19.2.20 (2026-11-18)，全部 neoforge |
| architectury | https://modrinth.com/mod/architectury-api/versions?g=1.21.1 | 1.21 线 loaders 集合 = {fabric, neoforge}，最高 1.21.9 |
| astralsorcery | https://www.curseforge.com/minecraft/mc-mods/astral-sorcery/files | AstralSorcery-1.21.1-2.0.3（2026-10-21 更新） |
| botania | https://maven.blamejared.com/vazkii/botania/botania-neoforge-1.21.1/ | 目录含 448→457-SNAPSHOT；Modrinth botania 1.21 版本数 = 0 |
| configuration | https://modrinth.com/mod/configuration/versions?g=1.21.11 | 4.1.0 forge/neoforge/fabric；同项目 1.20.1 = 3.1.0（与本地吻合） |
| curios | https://modrinth.com/mod/curios/versions?g=1.21.1 | 9.6.1+1.21.1、13.0.0+1.21.10、14.0.0+1.21.11 |
| embeddium | https://modrinth.com/mod/embeddium/versions?g=1.21.1 | 1.0.15+mc1.21.1；1.0.12-beta.1+mc1.21.4 |
| gcyr | https://modrinth.com/mod/gcyr/versions?g=1.21.1 | 1.20.1 到 mc1.20.1-0.2.9，1.21.1 只到 0.2.4 |
| gtceu | https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.21.1/maven-metadata.xml | 7.0.2 / 7.1.0-SNAPSHOT / 7.4.1-SNAPSHOT / 7.5.0、7.5.2-SNAPSHOT / 8.0.0-SNAPSHOT |
| gtnn | https://modrinth.com/mod/gtnn/versions | 1.20.1 1.3.10 = 本地版本；1.21 仅 1.0.8b |
| thaumcraft / forbidden_magic / tainted_magic / thaumictinkerer | https://github.com/thaumcraft-port/thaumcraft-addons | "Minecraft 1.21.1 / NeoForge / thaumcraft 4.2.3.5-1.21.1-port.0.1.0-20759"（四个 mod 同批） |
| thaumcraft（README 交叉验证） | https://github.com/thaumcraft-port/thaumcraft-4r/blob/main/README.zh-CN.md | 运行包命名 `1.21.1-neoforge-<构建编号>.zip`，并逐项列出 1.21.1 前置版本 |
| Registrate | https://maven.ithundxr.dev/snapshots/com/tterrag/registrate/Registrate/maven-metadata.xml | MC1.21-1.3.0+61…+67；maven.tterrag.com 止于 MC1.20-1.3.11 |
| oculus | https://modrinth.com/mod/neoculus | NeOculus，1.21.1，NeoForge（官方 Oculus 项目 1.21 版本数 = 0） |
| modularui | https://modrinth.com/mod/modularui/versions | game_versions 全集 = 1.20.1 / 1.12.2 / 1.7.10 |
| pollution | https://github.com/MineRealms/Pollution-Unofficial-1.20.1 | 仓库名限定 1.20.1；GTCEu 1.3.0 changelog "Added pollution"（机制级替代） |
| jei / jade / kubejs / ldlib / patchouli / rhino / terrablender / guideme / kotlin-for-forge | 各自 `https://modrinth.com/mod/<slug>/versions?g=1.21.1` | 见上表版本号 |

## 四、检索方法与覆盖范围

1. **MODRINTH API 直连可用**（未遇到 502/禁用），因此主体数据来自 API 而非搜索引擎，可复核：
   - `GET /v2/project/<slug>/version` — 取全量版本对象，按 `game_versions` 过滤 `1.21*`，读取 `version_number / loaders / date_published`；
   - `GET /v2/search?query=<q>&facets=[["versions:1.21.1","versions:1.21"],["categories:forge","categories:neoforge"]]` — 用于确认"可疑无 1.21"的项目是否真无；
   - `GET /v2/tag/game_version` — 校准 1.21 版本集合为 `1.21, 1.21.1 … 1.21.11`（本环境 2026 年表还存在 `26.1`~`26.4` 新版本号，不计入 1.21 判定）。
   - 抓取结果本地缓存于 `.local-cache/1.21-audit/_tmp/cache/*.json`（原始 API 响应，可复核），共 18 个项目。
2. **Maven 元数据核验**（Modrinth 不收录或滞后时的关键补充）：gtceu 1.21.1、Registrate、Botania（BlameJared）。
3. **GitHub raw 清单核验**：thaumcraft-port 的 addons 索引与 tc4r README，用于把 4 个 TC4 系 mod 一次性钉到同一个 1.21.1 构建批次。
4. **本地制品反查**：读取 bundle 内 JAR 的 `META-INF/mods.toml`（assimploader = MineRealms Team；configuration = Toma）确认项目身份；读取 `H:/MinecraftMods/GTCA/dependencies.gradle` 确认 GTCA 已存在 NeoForge 1.21.1 依赖节点。
5. **WebSearch 兜底**：仅用于 Modrinth 缺失的 3 处（Astral Sorcery、Botania 官方 1.21、Oculus 1.21），命中 CurseForge/mcmod.cn/maven 索引。

### "仅 1.20.1 / 未找到"三项的检索范围（逐项）

| modId | 已检索渠道与词条 | 结果 |
|---|---|---|
| assimploader | Modrinth 搜索 `assimploader`（0 命中）；项目全名为 "AssimpLoader - Advanced 3D Model System"，作者 MineRealms Team；bundle 来源为本地路径 `.local-cache/gcyr-client/mods/`；未在 CurseForge / GitHub 检索到公开仓库 | **未找到**任何公开版本（含 1.20.1 以外的版本），故 1.21 结论为"无公开实现"，非"上游拒绝支持" |
| modularui | Modrinth 项目 `modularui` 全量版本（88 条）→ `game_versions` 只有 1.20.1/1.12.2/1.7.10，1.21 计数 = 0；另试着按名称 facet 搜 `modular ui`（1.21.1+forge/neoforge，0 命中） | **确认仅 1.20.1**（1.20.1 公开最高 3.1.4，本地 3.3.1-SNAPSHOT 为未发布快照） |
| pollution | bundle 来源 URL `github.com/MineRealms/Pollution-Unofficial-1.20.1`（仓库名限定 1.20.1）；Modrinth 搜索 `pollution`（1.21 facet）命中的均为异名项目（pollution-of-the-realms、create-smog 等），非同一 mod；本地 JAR 路径在 `.local-cache/gcyr-client/mods/` 下已不存在，无法读 mods.toml 反查 | **确认仅 1.20.1**（独立 mod 无 1.21；但 GTCEu 1.21.1 内置污染机制，属机制级替代） |

### 置信度口径

- **高**：平台 API/元数据直接列出 1.21 制品，且项目身份有唯一锚点（同版本号或同 maven 坐标）
- **中**：存在 1.21 制品但形态特殊（快照 / 非官方分支 / 本地未完工节点 / 1.21 线疑似弃更），或项目身份靠间接证据锚定
- **低**：无（本次无低置信条目，但 `astralsorcery`、`botania`、`oculus`、`gtca`、`gtnn`、`modularui`、`pollution`、`assimploader` 八项需在迁移评估前二次确认）

## 五、需要注意的两个"陷阱"

1. **Modrinth 1.21 计数为 0 ≠ 无 1.21 实现**：Botania（官方 1.21 只在 maven 快照）、Registrate（1.21 制品在 ithundxr snapshots）、GTCEu 7.5.2-SNAPSHOT（maven），这三个若只查 Modrinth 会误判为"不支持"。
2. **版本号不可跨线比较**：jade 11.x→15.x、jei 15.x→19.x、kubejs 2001→2101、ldlib 1.0→2.2、terrablender 3.x→21.x、curios 5.x→14.x，均为按 MC 版本重编的独立版本线；`gtceu` 的 7.0.x(1.21.1) 与 7.5.x(1.20.1) 也不是同一条线（1.21.1 的 7.5.x 仅 SNAPSHOT）。
