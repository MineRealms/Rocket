# NeoForge 本地扩展联测 · 2026-12-12

使用 [GCYR 基础组合](11-runtime-check.md)，另加[专服扩展](server-extras.lock.json)。所有版本号与散列对应本地开发产物。开发分支尚未形成上游发布，重新编译的时间戳等元数据可能使散列改变。

| 项目 | 本地提交 | 实测 |
|---|---|---|
| Pollution | 3177f68 | 独立 Stonecutter 构建入口 multiversion，1.21.1 开发版 |
| AssimpLoader | 6f76d32 | 专服使用包含 LWJGL Core 的包。客户端另有不带 Core 的包，尚未进游戏 |
| GTCA | adf491f | 修正元素 ID、下界之星筛选、流体配方和外壳输入 |
| GTNN | 17e98ca | 修复材料注册、矿脉数据、装配线和 UV 反应堆原料 |
| KotlinForForge | 5.7.0-all | 与上述模组共存 |

## 运行与验证

基础清单仍为 14 个包。将专服扩展 JAR 与其锁文件放在独立目录。运行 GCYR 时在第 11 组的参数基础上加 `-PastraNeoServerExtras=<绝对路径>`。Gradle 初始化脚本按锁文件校验，专服扩展请勿混进客户端。

将 Pollution 仓库的 `multiversion/checks/pollution.js` 放在测试实例的 `kubejs/server_scripts` 下。运行 `multiversion/checks/verify.py` 检查开发 JAR 中的 20 个群系、16 条矿脉、13 条注魔配方、引用的放置特征、物品贴图和燃料条件。保留单独世界和本地回环端口。

早期构建 07630c3 的对照组成功加载 69,692 条配方，其中 97 条归属 Pollution，GTCA 的 SpaceMining 生成器保存 625 条。KubeJS 直接查询了 Rocket 需要的 `pollution:alfheim`、`astral_lens_basic`、`impuremana`、`infused_energy`、`infused_order`、`moonlight_resin`，并核验两条火箭燃料及对应生产配方、蒸馏和基础透镜配方。亚尔夫海姆在 (224, 83, -192) 定位到原野群系，同一列的基岩与活石均通过方块回读。

## 五项扩展一起运行

早期构建额外加入 GTNN 后，服务端加载 72,124 条配方。测试世界首次重启用时 8.775 秒，换成 Gradle 构建的 A835EF9E 包复测用时 9.212 秒。KubeJS 脚本返回 `POLLUTION_INTEGRATION_OK recipes=97`，基岩、活石回读及全维度存盘通过。

星辉 2.0.3 在一次默认并行加载时于 `CommonProxy.java:251` 发生 fastutil rehash 数组越界。联测使用测试实例 `config/fml.toml` 的 `maxThreads = 1`，未修改用户日常实例。该设置为规避措施，原因仍需进一步确认。

## 地下维度和工业魔法复测 · 2026-12-13

同一开发版本号的更新构建以锁文件 SHA-256 为准。GCYR 与全部五项扩展、官方 Botania、TC4R 和 KubeJS 同服。配方管理器加载 72,187 条配方，KubeJS 查询到 164 条 Pollution 配方，包含 13 条 TC4R 注魔、9 档注魔流体仓与 LV 启动配方。检查了 529 份 JSON、20 个群系和 16 条矿脉。新世界地下区块已加载，定位到岩浆洞穴 (-128, 126, -96)。区块存盘正常，未逐矿脉实挖或验证传送仪式。

本轮增加 60 个结构方块、14 台多方块控制器、9 级流体仓和 3 级魔法涡轮。在隔离存档运行 `checks/assembler.js` 与 `checks/turbine.js`。魔导组装机正确朝向成型，反向对照未成型。向空 LV 涡轮注入 320 mB 风要素后读到 2,048 EU 储能，未测净发电效率。

首台魔导组装机的自依赖通过原料和电压等价的 GT 启动配方处理。当前多方块以 EU 运行，未完成 Vis 和魔力修正。尚未从原料采集一路实际生产推进剂。

## 仍需完成

- GTCEu 在最终测试中有 13 条配方查找表写入警告，未发现 Pollution ID。GTNN 还缺 Ad Astra 和暮色森林的可选矿脉。

- Pollution 已复用 146 处 GT 材料构造定义。其余多方块与完整原料获取链、污染和神秘要素逻辑、其余维度、客户端渲染及飞行消耗平衡仍待完成。本组合必须安装官方 Botania，GCYR 燃料 JSON 有独立加载条件。
- 神秘能源的 VisChannel 冲突仍在。Rocket 本体尚未移植，Forge 原节点没有在本次实测中重新打包。
- 此轮测试覆盖专服启动、注册与区块生成，未覆盖完整游玩和热重载。已知 GT 动态战利品表重载错误、专服客户端类扫描提示和 GTCA 配方 IO 警告仍需跟踪。
