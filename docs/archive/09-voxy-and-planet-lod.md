# Voxy 与真实世界远景 LOD

轨道地形采样更新于 2026-12-19。下表的兼容性调查环境为 Forge 1.20.1 / 47.4.29、Java 17、IP Forge 3.0.7、Oculus 1.8.0、Embeddium 0.3.31。

## 选择

使用 ROCKET 自有的真实地表采样和 shader 投影。Voxy 保留为可选兼容目标，不作为当前依赖。

| 项目 | 核实结果 |
| --- | --- |
| 上游 Voxy | 官方版本页列出 Fabric，未提供 Forge 1.20.1 构建；依赖 Fabric/Sodium。见[官方版本](https://modrinth.com/mod/voxy/versions)、[上游元数据](https://github.com/MCRcortex/voxy/blob/dev/src/main/resources/fabric.mod.json)。 |
| 社区 Neo Voxy | README 列出 Forge 1.20.1、Java 17、Embeddium/Oculus 客户端构建，并声称 shader 支持；不能因此推断已兼容 IP。见[社区仓库](https://github.com/NHblock-Johnsnow/neo-voxy-multiversion/blob/multiversion/README_EN.md)。 |
| 许可 | 上游和上述 fork 保留 ARR 文本。当前只研究架构，不复制或捆绑其源代码/构建产物。见[上游许可](https://github.com/MCRcortex/voxy/blob/dev/LICENSE.md)。 |
| 数据接口 | 未确认稳定公开的 LOD 数据提供接口。不能把内部 WorldEngine 当成 ROCKET 的固定 API。 |
| shader / IP | Oculus 能加载该模组不代表 LOD 会参与当前 pack 的深度、IP 远端维度 pass、裁剪和融合；必须针对固定版本实测。 |

借鉴的是“分层数据、分级细节、持久缓存、有界上传”的组织方式。ROCKET 当前使用 2.5D 颜色/高度地图；Voxy 的体素 LOD 与原生几何绘制复杂得多，不能称当前实现已经等同 Voxy。

## 当前实现

1. 开启 `generateOrbitalTerrain` 后，玩家在主世界 Y ≥ 300 或进入地球轨道时，服务器以玩家的 X/Z 对应的主世界位置为中心，建立边长 32,768 格的地图。任一水平轴偏移超过 4,096 格会换中心，同一存档内的样本可以复用。
2. 对每个采样点，先用 `getChunkNow` 查看区块是否在内存。如果在，聚合该区块 16×16 列的高度、方块地图色和群系色。如果不在，优先读取旧版兼容的 `data/rocket_terrain_atlas_v2.dat` 实测值。
3. 未命中实测数据时，使用当前世界生成器的 `getBaseHeight(WORLD_SURFACE_WG)` 和 `BiomeSource.getNoiseBiome` 估算一个点的高度和地表色。查询不申请区块票据，不读取远端 region 文件。生成器无法查询时保留空白并记录失败。即使该区块过去生成过，卸载且无实测缓存时也走估算。
4. 实测值与估算值各自最多保留 65,536 条。只有实测值写入存档。估算值在关服后丢弃，不与其他存档共用。采样区块随正常游玩加载后，当前视图会排队更新已有的格子。队列最多 64 项，拥挤时可以手动刷新。
5. 地图依次细化到 16×16、32×32、64×64 和 128×128，最终每格跨度 256 方块。客户端在相邻样本之间插值。每 4 个游戏刻全服最多做一次新的地形查询，最多发送 16 个采样结果。按 20 TPS，整张图无缓存时约需 55 分钟，首轮 256 点粗图约需 51 秒。多人共享查询预算。
6. 本地已有区块的 4 方块/格地图叠加近处细节。Oculus shader 按真实 x/z 读取宽域 atlas，计算高度明暗、曲率和大气。Y1400 至 Space 任意高度沿用同一近轨道场景。
7. 主世界时间驱动地面到大气边缘的光照；H1240–1400 平滑切换到固定轨道太阳方向。进入近地轨道后，Space 的 `/time` 不改变地表或大气光照。shader 仅处理主世界/Space 的天空像素，不替换水下视图或其他维度。

## 操作与限制

- Forge 1.20.1 的 `config/immersiveastra-common.toml` 默认开启，NeoForge 1.21.1 的 `config/immersiveastra-flight.toml` 默认关闭，若存档有同名服务端配置，请核对其覆盖值。原有布尔开关保持有效。两版即使设为 `true`，轨道地图也不会为采样生成区块。
- 管理员使用 `/ia op terrain status` 查看进度。`measured` 包括当前实测及持久缓存，`estimated` 为估算，`failed` 为失败次数。`/ia op terrain refresh` 清空两种缓存并让活动视图重新采样。未加载位置的旧实测值也会被清除。
- [问题 #5 的存档实测](https://github.com/MineRealms/Rocket/issues/5)中，旧版用 FULL 票据生成整张地图时，主世界 region 增加约 16 GiB。增长来自实际区块及相邻生成依赖。升级会阻止这条采样路径继续扩张，既有区块不会自动删除。刷新地图或删除缓存文件无法回收这部分空间。请保留已有存档和建筑，勿批量删除 region 文件。
- 估算不反映玩家建筑、树木和结构的最终外观。实测也只聚合每个 256×256 格区域起点的一个区块。该区块内的放置和破坏会令实测样本失效。自然变化、爆炸或模组直接修改仍可能让缓存过时。
- 资源重载保留 CPU 地图，重建 GPU 纹理。当前宽域地图仅接入 Oculus 路径，无光影的原生回退仍使用局部地图。
- 有限 atlas 外围保持中性未采样底色，不冒充真实海洋。它不是无限世界生成器或完整星球地理。

## 存档回归

在 Forge 1.20.1 和 NeoForge 1.21.1 的独立普通世界上分别调用同一采样器。每个世界加速查询 16,384 个未探索位置并重复读取。两边都返回 341 种不同的颜色和高度组合，停服后目标区的 `region`、`poi` 和 `entities` 均为零个新增 `.mca` 文件。只在出生点对照区显式加载一个区块，持久缓存仅含这条实测记录。测试直接调用服务端采样路径，不覆盖客户端画面或所有第三方地形生成器。复现方式见[专服回归说明](../../tools/server_fixtures/docking/README.md#轨道地形采样)。

## 后续兼容门禁

Neo Voxy 单独验证：Forge 启动、Oculus 开关、ROCKET pack 深度顺序、主世界远景、Space 回看、IP 双向自然穿越、资源重载与登出清理。通过后才能列入兼容清单；找到许可允许、版本固定的公开接口后，再考虑共享数据。
