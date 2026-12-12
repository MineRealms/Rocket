# NeoForge 本地扩展联测 · 2026-12-12

使用 [GCYR 基础组合](11-runtime-check.md)，另加[专服扩展](server-extras.lock.json)。所有版本号与散列对应本地开发产物。开发分支尚未形成上游发布，重新编译的时间戳等元数据可能使散列改变。

| 项目 | 本地提交 | 实测 |
|---|---|---|
| Pollution | cdbdd69 | 独立 Stonecutter 构建入口 multiversion，1.21.1 开发版 |
| AssimpLoader | 6f76d32 | 专服使用包含 LWJGL Core 的包。客户端另有不带 Core 的包，已通过物品渲染测试 |
| GTCA | 89c4805 | 修正元素 ID、下界之星筛选、流体配方和外壳输入 |
| GTNN | fe48707 | 修复材料注册、矿脉数据、装配线和 UV 反应堆原料 |
| KotlinForForge | 5.7.0-all | 与上述模组共存 |

## 运行与验证

基础清单仍为 14 个包。将专服扩展 JAR 与其锁文件放在独立目录。运行 GCYR 时在第 11 组的参数基础上加 `-PastraNeoServerExtras=<绝对路径>`。Gradle 初始化脚本按锁文件校验，专服扩展请勿混进客户端。

将 Pollution 仓库的 `multiversion/checks/pollution.js` 放在测试实例的 `kubejs/server_scripts` 下。运行 `multiversion/checks/verify.py` 检查开发 JAR 中的 22 个群系、16 条矿脉、38 条注魔配方、引用的放置特征、物品贴图和燃料条件。保留单独世界和本地回环端口。

早期构建 07630c3 的对照组成功加载 69,692 条配方，其中 97 条归属 Pollution，GTCA 的 SpaceMining 生成器保存 625 条。KubeJS 直接查询了 Rocket 需要的 `pollution:alfheim`、`astral_lens_basic`、`impuremana`、`infused_energy`、`infused_order`、`moonlight_resin`，并核验两条火箭燃料及对应生产配方、蒸馏和基础透镜配方。亚尔夫海姆在 (224, 83, -192) 定位到原野群系，同一列的基岩与活石均通过方块回读。

## 五项扩展一起运行

早期构建额外加入 GTNN 后，服务端加载 72,124 条配方。测试世界首次重启用时 8.775 秒，换成 Gradle 构建的 A835EF9E 包复测用时 9.212 秒。KubeJS 脚本返回 `POLLUTION_INTEGRATION_OK recipes=97`，基岩、活石回读及全维度存盘通过。

星辉 2.0.3 在一次默认并行加载时于 `CommonProxy.java:251` 发生 fastutil rehash 数组越界。联测使用测试实例 `config/fml.toml` 的 `maxThreads = 1`，未修改用户日常实例。该设置为规避措施，原因仍需进一步确认。

## 前一构建 3177f68 的地下维度和工业魔法复测 · 2026-12-13

同一开发版本号的更新构建以锁文件 SHA-256 为准。GCYR 与全部五项扩展、官方 Botania、TC4R 和 KubeJS 同服。配方管理器加载 72,187 条配方，KubeJS 查询到 164 条 Pollution 配方，包含 13 条 TC4R 注魔、9 档注魔流体仓与 LV 启动配方。检查了 529 份 JSON、20 个群系和 16 条矿脉。新世界地下区块已加载，定位到岩浆洞穴 (-128, 126, -96)。区块存盘正常，未逐矿脉实挖或验证传送仪式。

本轮增加 60 个结构方块、14 台多方块控制器、9 级流体仓和 3 级魔法涡轮。在隔离存档运行 `checks/assembler.js` 与 `checks/turbine.js`。魔导组装机正确朝向成型，反向对照未成型。向空 LV 涡轮注入 320 mB 风要素后读到 2,048 EU 储能，未测净发电效率。

首台魔导组装机的自依赖通过原料和电压等价的 GT 启动配方处理。当前多方块以 EU 运行，未完成 Vis 和魔力修正。尚未从原料采集一路实际生产推进剂。

## 当前构建联测 · 2026-12-13

GCYR 59856bc、Pollution cdbdd69、GTCA 89c4805 和 GTNN fe48707 均为本地提交。使用 JDK 21 和 NeoForge 21.1.262，保留星辉单线程加载规避措施。最新锁文件按 SHA-256 校验，开发包的版本名没有递增。

| 检查 | 结果 |
|---|---|
| 专服配方 | 72,297 条，Pollution 命名空间 278 条。KubeJS 检查 38 条注魔、符文祭坛、27 档仓口配方和 GCYR 燃料。 |
| 维度 | 亚尔夫海姆、地下、血肉世界与半位面均可加载。地下桥梁定位到 (-576, ~, 176)。已召唤暴雪人和风要素史莱姆。 |
| 组装机与化反 | 正反结构对照通过。化反完成维护、提供持续供电后先后生产 16,000 mB 焚天烈焰推进剂、16,000 mB 龙脉星轨燃剂。 |
| 魔法与污染 | TC4R 充能节点向 LV Vis 仓供给 9 单位。相邻 Botania 池向魔力仓供给 512 Mana。净化测试消耗 100 mB 要素并输出 1,000 mB 水，区块污染从 10 降至约 7.3，包含常规排气及衰减。跨维度隔离与重启保存通过。 |
| 配方冲突 | 修复 GTNN、GTCA 的 13 条索引失败、钯分离前缀冲突和三条槽位超限。新样本需要在组装机用原样本和 144 mB 焊锡封装。 |
| 客户端 | 修正 GCYR 黑洞雾函数、GTCA OBJ 加载器、双层板和 GTNN 包装模型。实际渲染 136 个不同 Pollution 物品，没有缺失模型。 |

客户端保留基础组参数，使用 `-PastraNeoClientExtras=<客户端扩展目录>` 与 [client-extras.lock.json](client-extras.lock.json)。专服使用 [server-extras.lock.json](server-extras.lock.json)。两种参数互斥。客户端 AssimpLoader 不内嵌 LWJGL Core。将仓库的 `tools/neo-client-compat` 作为文件夹资源包启用，提供 Jade 神秘工匠设备名称、星辉液体粒子模型与 GT 剪刀基础模型。该资源包只处理本地联测组合。

## 仍需验证的边界

- 测试在隔离存档中直接注入原料和电力。未从采矿开始逐配方通关，未完成载人飞行。Rocket 本体仍为 Forge 1.20.1。亚尔夫海姆的生存入口依赖两条 IV 飞行记录，未削弱门槛。血肉世界和半位面未新增生存入口。
- 未在客户端实地遍历所有生物与结构，也未验证外部光影。ModularUI 测试物品仍提示缺少模型，专服仍有 LowDragLib 与 RuntimeDistCleaner 的客户端类扫描报错。
- 原组合外的神秘能源 VisChannel 冲突、GTNN 可选的暮色森林和 Ad Astra 矿脉不在实测范围。Forge 旧节点没有重新打包。星流校准核心当前用于合成，尚未迁移完整星图数据系统。
