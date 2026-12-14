# 开发运行环境依赖包

更新时间：2026-12-10。本轮只配置开发环境，不实现 EV/IV 魔法推进玩法。

## 1. 使用入口

工程：`forge`，Forge 47.4.29 / Minecraft 1.20.1。
进入工程目录后运行：

```powershell
.\gradlew.bat devBundleStatus --offline --no-configuration-cache
..\ia.bat client
..\ia.bat server
```

客户端使用 `run/`，专服使用 `run-server/`，GameTest 使用 `run-gametest/`。
不依赖作者机器的其他源码仓库或 `.local-cache/gcyr-client/mods`。
Gradle、Minecraft 和工具链本身仍需正常缓存或联网下载；JAR 入库不等于全工程首次构建可以离线。
游戏/源码工具链是 Java 17；Gradle 启动 JVM 以 wrapper 要求为准。
开发客户端的 Java 堆上限默认是 4 GiB，可用 `..\ia.bat client -PdevClientHeap=5g` 覆盖。

## 2. 固定集合

28 个原始 JAR，173,080,250 字节。版本、哈希、来源和许可证以
`libs/bundle.json` 为机器可读的权威记录，不使用模糊版本或实时更新。

| 内容 | 固定版本/范围 |
| --- | --- |
| GCYR | 0.2.9-SNAPSHOT，commit 2c5f875 的上游 CI 制品，不是本地编译 |
| GTCEu / GTNN / GTCA | 7.5.3 / 1.3.10 / 2.3.0 |
| AssimpLoader | 1.20.1-1.0.0-forge |
| Pollution | 当前源码 e2a6b8b 构建，发布版本 1.0.0-1.20.1-port.0.1.0 |
| TC4R | 20772；禁忌魔法 20766、污秽魔法 20769、神秘工匠 20772 |
| 星辉 / 植物魔法 | Astral Sorcery 1.20.1.0（源码 869ce1c）/ Botania 456 |
| AE2 | 15.4.10 Forge 官方发行 JAR |
| JEI / Jade | 15.74.0.234 / 11.13.3+forge |
| Oculus / Embeddium | 1.8.0 / 0.3.31+mc1.20.1 |
| 其他完整依赖/集成 | Curios、TerraBlender、Patchouli、AE2、GuideME、KubeJS、Rhino、Architectury、ModularUI、Configuration 3.1.0 |

仅加入 Pollution 已适配的三种 TC4R 附属，没有整包塞入全部附属。
不加入调用已移除 TC4R API 的旧 Thaumic Energistics 20711。

`runtime` 24 个 JAR，两端共用，包含 JEI；`shader` 2 个客户端渲染模组；
`compile` 2 个是从 GTM 原包抽出的 LDLib/Registrate，运行时由 GTM 内嵌版本提供。
KotlinForForge、MixinExtras、JEI 的 mezz_config 等使用原包 JarJar，不重复添加根 JAR。
Configuration 3.1.0 则明确作为根依赖提供：GCYR 实际使用其 YAML API，GTM 内嵌的 2.2.0 不够。

## 3. Gradle 接入方式

`build.gradle` 引入 `gradle/dev-mods.gradle`，用本地 Ivy 坐标和 Renamer 重映射生产 JAR。
所有重映射输出进入 `build/dev-mods`，不会替换/重打包提交在 `libs` 中的原始 JAR。

AE2 使用保留 Forge SRG 字段名的官方发行 JAR，Gradle 只重映射开发副本。
打包脚本验证发行包的 SHA-256，避免将 Gradle 缓存里的开发版带入专服并触发 AE2 空间存储 Mixin 错误。
[AE2 15.4.10 Forge 发布页](https://modrinth.com/mod/ae2/version/7KVs6HMQ)

TerraBlender 原始 AT 含 Forge 合法的 `*()` 通配符，Renamer 2.2.3 的 ASM 描述符解析会报错。
脚本只对构建副本临时补返回类型，重映射后恢复 `*()`，保留通配权限语义。
此工作绕过构建工具的问题，不修改第三方业务类或发布制品。

GTM 构建副本中的 LDLib/Registrate 替换为对应的重映射副本，解决内嵌库仍引用 SRG 字段的问题；
不增加根库、不改原始 GTM。生产依赖的 Mixin refmap 另外通过生成的 SRG→Mojang 映射在启动时转换。
JEI 的内嵌 `mezz_config` 也单独重映射，再嵌回构建副本。当前捆绑版本的配置库参与 Forge 网络握手，因此使用该整合包联机时，客户端和专服同时加载 JEI。
开发模式从目录加载 Astra，不会读取成品 JAR 的 `MixinConfigs` 清单，因此全部 run 配置
显式传入四个 Astra Mixin 配置；否则开发启动会漏掉自己的载具、碰撞与兼容补丁。

Pollution 当前发布源码仍引用旧 GCYR `common.data.GCYRRecipeTypes.ROCKET_FUEL_RECIPES`，
当前 GCYR 快照已改成 codec `rocket_fuel`。Astra 按实际类/方法签名启用一个可选 Mixin，
只跳过其 `GCYRRocketFuels.init` 中两条旧配方，防止启动崩溃；其他魔法燃料生产、
GTNN 火箭发动机和 Pollution 其他配方保留。**这两种燃料的新版 GCYR 原生火箭支持尚未实现**，
不能把旧持续时间直接当作新版比能；后续按 37 号推进计划单独设计，不在这里擅改平衡。

`-PdevBundledMods=false` 可以关闭整套运行宿主，编译宿主仍保留；本轮不验收无 GCYR 启动。
`-PdevShaders=false` 可以停用开发客户端 Oculus/Embeddium。
固定版本 JEI 随 `runtime` 进入开发专服。Oculus 与 Embeddium 随 `shader` 进入开发客户端。

## 4. 默认光影

`libs/shaderpacks/RocketFlow_ROCKET.zip` 是完整开发光影包，包含现有 RocketFlow 基底、
AssimpLoader 扩展及仓库内最新 Astra overrides，保留原始许可证与来源说明。
`prepareDevClientBundle` 复制到 `run/shaderpacks/`，仅在 `config/oculus.properties`
不存在时写入 `enableShaders=true`、`shaderPack=RocketFlow_ROCKET.zip`，不覆盖已有玩家设置。
已有配置关闭光影时，需在游戏菜单自行启用，或明确调整该配置。

通过 Forge 的 `runClient` 任务启动时，光影模组进入游戏运行时，Forge 才能注册 Oculus 和 Embeddium 的混入。单独运行 `runServer` 和 `runGameTestServer` 无需光影依赖。启动后检查客户端日志中的 `Using shaderpack: RocketFlow_ROCKET.zip`，只看到打包清单里的 SHADERS 数目无法确认实际加载。

要用轨道舱壁和船坞的高分辨率材质，在 RocketFlow 的光影设置里选择 labPBR。当前包把该选项写入实例的 `shaderpacks/RocketFlow_ROCKET.zip.txt`，对应 `RP_MODE=3`。更换实例时，保留各自的光影设置。

## 5. 更新和检查

```powershell
python -m pip install tomli # 仅 Python 3.10 需要；3.11+ 使用标准库 tomllib
python -B tools/package_dev_libs.py
python -B tools/audit_dev_libs.py --manifest forge/libs/bundle.json --shaders
python -B -m unittest discover -s tools/tests -p test_audit_dev_libs.py -v
```

`package_dev_libs.py` 是维护者重新制快照工具，需要来源工程和本地发布包；普通开发者不需要运行。
Pollution 构建时需将 `ProcessResources.filteringCharset` 固定为 UTF-8，避免 Windows 默认编码破坏描述文本。
本次提交的 Pollution 已重建，`mods.toml` 严格 UTF-8/TOML 解析通过。

Python 审计验证文件路径、字节数、哈希、真实 modId/版本、JarJar 和强制依赖存在性。
它不验证 Maven 版本范围、方法/字段 ABI、Mixin 命中及玩法正确性；这些由真实启动/运行另外验证。

## 6. 2026-12-10 依赖包首次验收

- 14 个依赖检查脚本测试通过。
- 文件/哈希/依赖存在性审计通过：28 个 JAR，0 个问题；25 项版本范围留给 Forge 验证。
- `build prepareDevClientBundle --offline --no-configuration-cache --console=plain` 通过，
  包括 Celestial 2060、Progression 157、HV Flight 176572 项断言。
- 整包 `runServer --offline --no-configuration-cache --console=plain` 到达
  `Done (62.749s)!`，GCYR provider 就绪，14 个路线绑定。Pollution 旧燃料保护 Mixin 实际命中。
  `list` 返回 `There are 0 of a max of 20 players online:`；`stop` 正常保存所有维度并退出 0。
- 首次验收完成了客户端依赖重映射与光影准备。2026-12-11 后续验收启动了关闭光影的开发客户端，验证了工作流、JEI 拖放与返航平台画面。对应玩法见 [工作流教程](43-telemetry-workflows.md)。
- 已知非阻塞问题：第三方专服类扫描仍有客户端类警告、联网公钥拉取失败；
  部分 GT/TC4R 配方为空或冲突，日志还包含 Astra 的 `hv/seal`、`station/s0_floor`、
  `lunar_industrial/gtca/lunar_lander_dural` 等配方未加入查询库的警告。
  本轮未修复这些配方，不能将启动成功作为材料/研究/登月链完整可玩的证明。
- 原始/修改/回滚构建配置的同输入检查、命令和字面输出保留在
  `.local-cache/dev-runtime-transaction/VERIFICATION.txt`；不把这个机器环境证据目录提交到仓库。

许可证及声明见 `libs/licenses/README.md`。所有这些依赖都不会嵌入 Astra 成品 JAR；
成品内保留的 Orekit 数学库是此前既有 JarJar 行为，与本次开发模组集合无关。
