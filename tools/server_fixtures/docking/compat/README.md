# 外部船体的只读碰撞检查

测试所需环境为 JDK 21 和 Python 3.9+。两个脚本默认离线，不启动 Minecraft 或 Gradle。正式代码见 [ExternalHulls.java](../../../../common/src/main/java/cn/minerealms/ImmersiveAstra/belt/salvage/ExternalHulls.java)。

## 复查方法

在仓库根目录运行以下命令。Windows 下可将 `python` 换成 `py -3`。

```sh
python tools/server_fixtures/docking/compat/check.py
python tools/server_fixtures/docking/compat/smoke.py
```

`check.py` 从操作系统临时目录的 `astra-salvage-compat` 子目录读取四个固定版本的官方发布包。已有本地副本可用 `--dir` 指定目录。首次准备缓存可手动加 `--fetch`，按 [releases.json](releases.json) 中的 Modrinth CDN 链接直连下载，禁用系统代理。脚本拒绝下载到仓库，已有文件校验失败时不会覆盖。只检查某一端可重复指定 `--only vs`、`--only sable`、`--only create20` 或 `--only create21`。

第一项核对文件大小、SHA-512、加载器声明、mod ID 及 23 个公开 JVM 成员的名称、静态性和描述符。脚本用 `javap` 读取 class 文件，包含临时解出的 Ponder 和 Sable Companion，未执行发布包代码。

第二项编译实际的 ExternalHulls，用临时生成的最小测试替身运行 3 个独立 JVM，覆盖未安装、已安装却无法解析类和 17 个坐标及实体生命周期边界。错误分支检查保守阻塞和单次告警。替身只验证调用方式与分支，无法替代带有模组、Mixin 和动态类加载器的专服测试。

## 独立运行检查

在生产包构建完毕后运行 `python tools/server_fixtures/docking/compat/standalone.py`。此项只需 Python 3.11+，不需要下载其他模组。可传入一个或多个待检查的 IA jar 路径。检查覆盖加载器声明、嵌套 jar、核心飞行和货运类。另用未添加物理模组的独立服启动主带夹具，日志应显示 `BELT_OPTIONAL loaded=[]`。

常规飞船接驳内容可独立离线审计：`python tools/server_fixtures/docking/compat/audit_vessel_content.py`。脚本检查普通块注册数、所有 `vessel_` 模型与方块状态的本地引用、贴图文件、双端掉落表和镐子/工具等级标签、Forge 中英文本及 NeoForge 语言生成链，并核对 GT 配方使用的登记 ID 和五档已有发动机配方。纹理还在绘制时可加 `--skip-missing-textures`，其余引用与配方审查仍会执行。

## 查询规则

| 后端和核对版本 | 坐标与判定 |
| --- | --- |
| [Valkyrien Skies 2.4.11 · Forge 1.20.1](https://modrinth.com/mod/valkyrien-skies/version/pOkdwuUh) | [VSGameUtils](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/kotlin/org/valkyrienskies/mod/common/VSGameUtils.kt#L490-L491) 的 `getShipsIntersecting(Level,AABB)` 按维度和世界包围盒查询船只。另用 [isChunkInShipyard](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/9a09dd2609d482948f261a02c8103c1ba44ba5c1/common/src/main/kotlin/org/valkyrienskies/mod/common/VSGameUtils.kt#L265-L273) 拦截远端船体存储区。 |
| [Sable 2.0.6 · NeoForge 1.21.1](https://modrinth.com/mod/sable/version/fg9dTRz9) | [SubLevelContainer](https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/common/src/main/java/dev/ryanhcode/sable/api/sublevel/SubLevelContainer.java#L322-L350) 的 `inBounds(int,int)` 使用区块坐标。对实际世界区域，将绝对 AABB 转为 `BoundingBox3d`，再交给 [queryIntersecting](https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/common/src/main/java/dev/ryanhcode/sable/api/sublevel/SubLevelContainer.java#L469-L470)。容器未初始化时暂停相关操作。 |
| [Create 6.0.8 · Forge 1.20.1](https://modrinth.com/mod/create/version/8amzvn9x) 和 [Create 6.0.10 · NeoForge 1.21.1](https://modrinth.com/mod/create/version/UjX6dr61) | [ContraptionHandler](https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/ContraptionHandler.java) 按世界保存弱引用。读取仍然存活、未移除且同级的 [实体](https://github.com/Creators-of-Create/Create/blob/mc1.21.1-6.0.10/src/main/java/com/simibubi/create/content/contraptions/AbstractContraptionEntity.java) 的世界包围盒，可覆盖车头远离当前区块的长列车。本地实体查询补充刚生成、尚未进入引用表中的结构。 |

在服务器线程按整次移动的扫掠盒检查，切勿每格遍历一次 Create 引用表。区块索引使用 `floor(min) >> 4` 到 `floor(nextDown(max)) >> 4`，负坐标、半开边界和整段跨越均纳入测试。默认保护所有外部结构，未尝试从船体推导其所有者或改写其他模组的权限。

此处提供保守的占用检查。旋转船体外包盒的空隙也可能被判为占用，前后两个查询之间穿越的外部高速物体仍需联机对撞验证。它不接管外部船体的控制权，也不向其他物理引擎写入数据。
