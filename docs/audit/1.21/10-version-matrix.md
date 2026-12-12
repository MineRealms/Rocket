# 1.21.1 NeoForge 依赖矩阵

[复核记录](11-runtime-check.md) · [JSON](10-version-matrix.json) · [补充包](neoforge-1.21.1.lock.json)

36 条记录含基础依赖、替代项、库和别名。按 `status1211` 判断组合兼容性。`has121` 只描述是否有相关实现。开发服加载不代表每项功能均验证。

| 依赖与来源 | 1.20.1 | 1.21.1 目标 | 状态 | 说明 |
|---|---|---|---|---|
| [ae2](https://modrinth.com/mod/ae2/versions?g=1.21.1) | 15.4.10 | 19.2.20 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [architectury](https://modrinth.com/mod/architectury-api/versions?g=1.21.1) | 9.2.14 | 13.0.12+neoforge / 13.0.12+fabric | 待测 | 1.21 起不再发布 Forge 变体（仅 NeoForge + Fabric），1.21 线最高覆盖 1.21.9。 |
| [assimploader](https://github.com/MineRealms/AssimpLoader/tree/3887a712) | 1.0.0 | 1.0.0 | 开发服加载 | 6f76d32，专服加载成功。客户端包不含 LWJGL Core，未进游戏。 |
| [astralsorcery](https://www.curseforge.com/minecraft/mc-mods/astral-sorcery/files/9281073) | 1.20.1.0 | 2.0.3 | 开发服加载 | 发布 JAR 2.0.3.59 要求 ObserverLib 和 Curios，未要求 Gander。 |
| [botania](https://maven.blamejared.com/vazkii/botania/botania-neoforge-1.21.1/457-SNAPSHOT/) | 1.20.1-456-FORGE | 457-SNAPSHOT | 开发服加载 | 官方 457-20261116.071116-33，需 Patchouli、Curios 和 NeoForge 21.1.262+。 |
| [configuration](https://modrinth.com/mod/configuration/versions?g=1.21.11) | 3.1.0 | 3.1.1-neoforge | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [curios](https://modrinth.com/mod/curios/versions?g=1.21.1) | 5.14.1+1.20.1 | 9.5.1+1.21.1 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [embeddium](https://modrinth.com/mod/sodium/version/uMOpc5uV) | 0.3.31+mc1.20.1 | Sodium 0.8.13 | 待测 | 本方案换用 Sodium，0.8.15 要求 NeoForge 21.1.262+。 |
| [forbidden_magic](https://github.com/thaumcraft-port/thaumcraft-4r/releases/tag/build-20795-20261208T094117Z-320a8a) | 0.574-20766 | 0.574-20793 | 开发服加载 | 官方 Botania 457 联测通过。 |
| [gcyr](https://github.com/MineRealms/GCYR/tree/dc42c2d848b12f29035bade831f6c5a336d3cfd5) | 0.2.9-SNAPSHOT | 0.2.9 | 开发服加载 | multiversion 本地 dc42c2d，NeoForge 21.1.262。 |
| [gtca](https://github.com/MineRealms/GregTech-Community-Additions/tree/4511a217) | 2.3.0 | 2.3.0 | 开发服加载 | adf491f，带 GTNN 和不带 GTNN 均通过专服启动。 |
| [gtceu](https://maven.gtceu.com/com/gregtechceu/gtceu/gtceu-1.21.1/maven-metadata.xml) | 7.5.3 | 7.5.2-20260226.183513-2 | 开发服加载 | 锁定 70f7569，后一个快照包名变化且枚举路径有误。 |
| [gtnn](https://github.com/MineRealms/GTNN/tree/ce8a9714) | 1.3.10 | 1.3.10 | 开发服加载 | 17e98ca，修复注册时机、矿脉与配方原料。专服与 GTCA 联测通过。 |
| [guideme](https://modrinth.com/mod/guideme/versions?g=1.21.1) | 20.1.14 | 21.1.22 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [jade](https://modrinth.com/mod/jade/versions?g=1.21.1) | 11.13.3+forge | 15.10.6+neoforge | 开发服加载 | 保留联测版本。 |
| [jei](https://modrinth.com/mod/jei/versions?g=1.21.1) | 15.74.0.234 | 19.76.1.484 | 开发服加载 | 需要 mezz_config，mezz_config_gui 是客户端可选项。 |
| [kubejs](https://modrinth.com/mod/kubejs/versions?g=1.21.1) | 2001.6.5-build.16 | 2101.7.2-build.382 | 开发服加载 | 配方事件及重载实测通过。 |
| [ldlib](https://modrinth.com/mod/ldlib/versions?g=1.21.1) | 1.0.40.b | mc1.21.1-1.0.35.a-neoforge | 开发服加载 | GCYR 使用第一代 API。 |
| [modularui](https://maven.gtceu.com/brachy/modularui/modularui-mc1.21.1/3.3.1-SNAPSHOT/) | 3.3.1-SNAPSHOT | 3.3.1-20261125.110835-9 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [oculus](https://modrinth.com/mod/iris/version/KduFYu4t) | 1.8.0 | Iris 1.8.14-beta.1 | 待测 | 替换原品牌，须重做管线适配。 |
| [patchouli](https://modrinth.com/mod/patchouli/versions?g=1.21.1) | 1.20.1-85-FORGE | 1.21.1-93-neoforge | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [pollution](13-local-ports.md) | 1.0.0-port | 1.0.0-1.21.1-alpha.1 | 开发服加载 | 3177f68，本地开发版，双维度、火箭配方与魔法涡轮已测，完整内容未迁完。 |
| [rhino](https://modrinth.com/mod/rhino/versions) | 2001.2.3-build.10 | 2101.2.7-build.85 | 开发服加载 | 与 GCYR KubeJS 锁定版本配套。 |
| [tainted_magic](https://github.com/thaumcraft-port/thaumcraft-4r/releases/tag/build-20795-20261208T094117Z-320a8a) | 8.1.1-20769 | 8.1.1-20793 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [terrablender](https://modrinth.com/mod/terrablender/versions?g=1.21.1) | 3.0.1.10 | 4.1.0.8 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [thaumcraft](https://github.com/thaumcraft-port/thaumcraft-4r/releases/tag/build-20795-20261208T094117Z-320a8a) | 4.2.3.5-20772 | 4.2.3.5-20795 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [thaumictinkerer](https://github.com/thaumcraft-port/thaumcraft-4r/releases/tag/build-20795-20261208T094117Z-320a8a) | 2.5-20772 | 2.5-20793 | 开发服加载 | 官方 Botania 457 联测通过。 |
| [Registrate](https://maven.ithundxr.dev/snapshots/com/tterrag/registrate/Registrate/maven-metadata.xml) | 1.3.11 | MC1.21-1.3.0+67 | 开发服加载 | 库：maven.tterrag.com 只到 MC1.20-1.3.11（本地即此版，被 gtceu jarJar 内嵌），1.21 制品 MC1.21-1.3.0+61..+67 在 maven.ithundxr.dev/snapshots。 |
| [kotlinforforge](https://modrinth.com/mod/kotlin-for-forge/versions) | (未在 bundle，属 dev 依赖) | 5.7.0 | 开发服加载 | 5.7.0-all 已与 Pollution 和 GTCA 一起加载。 |
| [mezz_config](https://modrinth.com/mod/mezzconfig) | (JEI 内置) | 0.7.3 | 开发服加载 | JEI 19.76.1.484 要求独立安装核心。 |
| [mixinextras](https://github.com/LlamaLad7/MixinExtras) | (dev 依赖) | 0.3.x/0.4.x 通用 | 库或别名 | 纯 Java/Mixin 扩展库，与 MC 版本弱耦合，1.21 环境通用（GTCA 1.21.1 节点即通过 forge.mixinExtras.common 使用）。 |
| [EvalEx](https://github.com/ezylang/EvalEx) | (dev 依赖) | 不适用 | 库或别名 | 纯 Java 表达式求值库（ezylang/EvalEx），不受 MC 版本约束。 |
| [configuration-forge](https://modrinth.com/mod/configuration/versions) | 2.2.0 | 见 configuration | 库或别名 | 与 configuration 同一项，不另装 Forge 版本。 |
| [orekit](https://www.orekit.org/) | 12.2.1 | 12.2.1（当前版本，与 MC 无关） | 库或别名 | 纯 Java 航天轨道力学库（Hipparchus 系），不受 MC 版本约束，1.21 迁移无需换版。 |
| [observerlib](https://www.curseforge.com/minecraft/mc-mods/observerlib/files/8726128) | — | 1.10.3 | 开发服加载 | GCYR NeoForge 开发环境联测通过。 |
| [thaumicenergistics](https://github.com/thaumcraft-port/thaumcraft-addons/tree/main/mods/1.21.1) | 20711 (Pollution compileOnly) | tc_energy 2.4.17-alpha | 冲突 | Pollution 可选。实测 tc_energy 在 TC4R 20795 注册阶段缺少 VisChannel，未加入锁文件。 |

详见 [Pollution 直接依赖复核](12-pollution.md)。

[本地专服扩展联测](13-local-ports.md)含 5 项本地补充依赖。开发版仅覆盖部分原版内容。
