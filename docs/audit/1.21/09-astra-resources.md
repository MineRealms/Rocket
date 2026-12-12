# 09 · Astra 资源/数据文件在 1.21 的格式兼容与内容缺失（本地审计）

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计对象：`forge-1.20.1-47.4.29-mdk/src/main/resources` + `shaderpack-extension/` + `art/`
- 审计日期：2026-12-12
- 方法：全量文件枚举/分类 + 代表性 JSON 抽读 + 与 1.21/1.21.1 数据包/资源包格式对照（引用 07 组官方证据）
- 只读审计，未修改任何源文件

## ① 资源清单统计（src/main/resources）

| 类别 | 数量 | 说明 |
|---|---|---|
| `assets/immersiveastra/spacecraft/**` | **1044** | 自研航天器/发射场部件 JSON + 贴图 + 原生 manifest；最大资产块 |
| `assets/immersiveastra/models/**` | 197 | block/item 模型 |
| `assets/immersiveastra/textures/**` | 85 | 方块/物品贴图 |
| `data/immersiveastra/assimp_collision_models/**` | 82 | 自研 OBJ 碰撞网格（hv/、launch/、medium/、lunar/） |
| `data/immersiveastra/assimp_mesh_collisions/**` | 78 | 自研碰撞参数 JSON |
| `assets/immersiveastra/blockstates/**` | 60 | 方块状态 |
| `data/immersiveastra/gtceu/bedrock_ore_veins/**` | 24 | **GTCEu 格式**基岩矿脉定义（mining/ev、mining/iv…） |
| `data/immersiveastra/worldgen/configured_feature/**` | 20 | **原版/Forge 格式**矿脉 feature |
| `data/immersiveastra/loot_tables/**` | 18 | 方块战利品表 |
| `data/immersiveastra/tags/**` | 12 | 自研方块 tag（`tags/blocks/*`） |
| `assets/immersiveastra/shaders/**` | 10 | 5 组 `.json` + `.vsh/.fsh`（orbit_sky、orbit_surface、rocket_plume 等） |
| `assets/immersiveastra/lang/**` | 8 | `en_us.json`(533 键) / `zh_cn.json`(合并) + hv/station/lunar 三对拆分文件（冗余，见 ③） |
| `assets/immersiveastra/sounds/**` | 5 | ogg；另有 `sounds.json` |
| `data/immersiveastra/forge/biome_modifier/**` | 5 | **Forge 专有目录/格式** |
| `data/immersiveastra/recipes/**` | 5 | 原版配方 |
| `data/immersiveastra/celestial/**` | 2 | `bodies.json` + JPL `de430/lnxp1990.430`（Orekit 星历，自研） |
| `data/minecraft/tags/blocks/**` | 2 | `needs_iron_tool`、`mineable/pickaxe` |
| `data/forge/tags/fluids/**` | 1 | `liquid_starlight`（Astral Sorcery 兼容） |
| 其它自研数据 | 4 | `elevator_collision.json`、`heavy_ground_structure.json`、`telemetry/center_layout.json`、`mining/*.glb`(4) |
| `pack.mcmeta` | 1 | `pack_format: 15` |
| 4 个 mixin 配置 + `mods.toml` | 5 | 见 08 组 |

## ② 格式差异矩阵

| 类别 | 1.20.1 现状 | 1.21 / 1.21.1 要求 | 改动 | 证据 | 置信度 |
|---|---|---|---|---|---|
| `pack.mcmeta` | `pack_format: 15` | 资源包 **34**、数据包 **48**（1.21/1.21.1） | 必改；若同时作资源+数据包，按主用途取值 | 07 组：minecraft.wiki / zh.minecraft.wiki | 高 |
| 配方目录 | `data/<ns>/recipes/` | **`data/<ns>/recipe/`**（1.21 去复数） | 目录改名 | 07 组：neoforged 21.0release、Data_pack_format | 高 |
| 战利品表目录 | `data/<ns>/loot_tables/` | **`data/<ns>/loot_table/`** | 目录改名 | 同上 | 高 |
| 方块/物品/流体 tag 目录 | `tags/blocks/`、`tags/items/`、`tags/fluids/` | **`tags/block/`、`tags/item/`、`tags/fluid/`** | 目录改名（Astra 有 `tags/blocks` 12 个、`data/minecraft/tags/blocks` 2 个、`data/forge/tags/fluids` 1 个） | 同上 | 高 |
| Forge 通用 tag 命名空间 | `data/forge/tags/fluids/*` | NeoForge 1.21 与 Fabric 统一为 **`data/c/tags/fluid/*`**；`forge:` tag 不再被 NeoForge 识别 | 目录+命名空间改写；GTCEu 配方里的 `forge:plates/*` 也需换 `c:plates/*` 或 GTCEu 自有 tag | 07 组：20.2release「tags 暂留 forge 命名空间，1.21 起与 Fabric 统一」 | 高 |
| 生物群系修改器 | `data/<ns>/forge/biome_modifier/*.json`，`type: "forge:add_features"`，`forge:conditions` | **`data/<ns>/neoforge/biome_modifier/*.json`**，`type: "neoforge:add_features"`，`neoforge:conditions` | 目录 + 两个字符串替换（5 个文件） | 07 组；NeoForge 包命名空间迁移 | 高 |
| 世界生成 feature 条件 | `configured_feature` 内 `forge:conditions` + `forge:mod_loaded` | `neoforge:conditions` + `neoforge:mod_loaded` | 20 个文件批量替换 | 同上 | 高 |
| 维度定义 | `data/<ns>/dimension/space.json`（`type` + `generator: flat`） | 目录/字段不变（1.21→1.21.1 无变更） | 无需改 | 07 组：维度定义格式 wiki | 高 |
| 维度类型 | `data/<ns>/dimension_type/space_type.json`，`monster_spawn_light_level: 0`（**整数**） | 1.20.5+ 该字段改为 **IntProvider**（如 `{"type":"minecraft:uniform","min_inclusive":0,"max_inclusive":7}` 或 constant）；整数形式可能不再接受 | **必改一处**，否则维度加载失败 | 07 组（1.20.5 数据格式变更）；建议实机验证 | 中高 |
| 模型/blockstate | 标准 1.20.1 `variants`/`parent` 格式 | 1.21.1 基本不变（item model 大改在 1.21.4 的 `items/` 定义） | 锁定 1.21.1 可不动 | 06/07 组；1.21.4+ 需重做物品模型 | 中高 |
| 核心 shader JSON | `assets/<ns>/shaders/core/*.json`（`blend`/`vertex`/`fragment`/`attributes`/`samplers`/`uniforms`） | **1.21.1 仍支持 CoreShader JSON**；1.21.2+ 改为 `ShaderProgram`/`RenderPipeline` 定义，格式不同 | 锁 1.21.1 可保留；升 1.21.2+ 需重写 5 组 shader 定义 | 06 组 | 中高 |
| 声音 | `sounds.json` + ogg | 格式不变 | 无 | 07 组 | 高 |
| 语言文件 | `en_us.json` / `zh_cn.json` 已含全部键（hv 38 键全部并入 en_us）；另有 `hv_/station_/lunar_` 拆分文件 | 原版只加载 `lang/en_us.json`、`lang/zh_cn.json`；拆分文件不被读取 | **无内容缺失**；可删冗余文件，或维持现状（无害） | 本地核对：hv_en_us 38 键与 en_us 100% 重叠 | 高 |
| GTCEu 基岩矿脉 | `data/<ns>/gtceu/bedrock_ore_veins/<tier>/<name>.json`（`dimension_filter`/`weight`/`yield`/`materials`） | 依赖 GTCEu 1.21 的数据加载 codec；GTCEu 7.0.2/8.0 的目录/字段可能变化 | 24 个文件需按目标 GTCEu 版本重核 | 01 组（GTCEu API 大改） | 中 |
| GTCEu 矿石方块 id | `gtceu:ilmenite_ore` 等 | GTCEu 1.21 材料/方块注册可能改名或走不同 tag | 需逐项核对 | 01 组 | 中 |
| 自研 JSON（spacecraft 1044、assimp 160、celestial、telemetry、elevator_collision） | 自有 Gson/自定义解析，不经 MC 数据包加载器 | **不受 MC 版本影响** | 可原样迁移 | 本地：均由 `cn.minerealms` 代码解析 | 高 |

## ③ 内容缺失与重写清单

**不受影响（可原样带走）**
- 1044 个 spacecraft 部件 JSON 与贴图、85 张方块贴图、197 个模型、60 个 blockstate（1.21.1 内）
- 82 个 OBJ 碰撞网格 + 78 个碰撞 JSON + `elevator_collision.json`、`heavy_ground_structure.json`
- `celestial/bodies.json` + JPL DE430 星历（Orekit 直接读 classpath）
- `telemetry/center_layout.json`、`mining/*.glb`

**需机械改写（不丢内容）**
- `pack.mcmeta`、`recipes/`→`recipe/`、`loot_tables/`→`loot_table/`、`tags/blocks|fluids`→`tags/block|fluid`
- `forge:` tag/条件/生物群系修改器 → `c:` / `neoforge:`
- `dimension_type` 的 `monster_spawn_light_level` → IntProvider
- 5 个 `shaders/core/*.json` 仅在升到 1.21.2+ 时才需重写

**可能真缺失/需重做**
1. **GTCEu 数据驱动的 24 个基岩矿脉 + 20 个 ore feature**：依赖 GTCEu 1.21 的 codec 与材料 id；若 GTCEu 1.21 未移植对应材料/矿脉系统，月球采矿内容会缺（与 01 组「GTCEu 1.21 落后 9 个月」叠加）。
2. **`data/forge/tags/fluids/liquid_starlight.json`**：1.21 若 Astral Sorcery 改用 `c:` tag，该兼容文件失效；需按 04 组确认 Astral Sorcery 1.21 的流体 tag 名。
3. **配方中的 `forge:plates/*`、`forge:circuits/*`、`forge:rods/*`**：GTCEu 1.21 的 tag 命名若改为 `c:`/`gtceu:`，5 个原版配方 + 大量 GT 配方生成代码需同步改；这是「编译能过但配方全空」的典型风险（docs/38 已记录 1.20.1 就存在配方未进查询库的警告）。
4. **`data/immersiveastra/gtceu/**` 目录本身**：GTCEu 8.0 若改数据目录名，整个月球矿脉内容不会被加载（静默缺失，不报错）。

## ④ 可复用资产结论

- 资源层 **95% 以上是自研资产**，与 MC 数据格式解耦；迁移成本集中在约 **60 个原版/Forge 格式 JSON**（配方 5、战利品 18、tag 15、feature 20、biome_modifier 5、维度 2）的目录与字段改写。
- `pack_format`、目录去复数、`forge:`→`c:`/`neoforge:`、`monster_spawn_light_level` 是**四个确定性破坏点**，漏改会导致资源包不加载/维度加载失败/配方与矿脉静默消失。
- 无需重建 1044 个 spacecraft 资产，也无需重做星历与碰撞数据；这对迁移工作量是最大的利好。
