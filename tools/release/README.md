# 专服发布文件核对

在仓库根目录使用 Python 3.11 以上版本。脚本只读取显式指定的文件和仓库锁文件。输出目录必须在仓库外且尚未创建，父目录须已存在。每次重建都选择新目录。校验通过后得到 `mods/` 和 `release.json`。失败时若留下 `pending/`，其中的文件还未通过全部检查。

| 目标 | 依赖 | 项目发布包 |
| --- | --- | --- |
| Forge 1.20.1 / 47.4.29 / Java 17 | [bundle.json](../../forge/libs/bundle.json) 的 24 个 runtime 包 | IA、文明、盗贼 1.0.0 |
| NeoForge 1.21.1 / 21.1.262 / Java 21 | [基础运行包](neo-host.lock.json) 6 个、[补充包](../../docs/audit/1.21/neoforge-1.21.1.lock.json) 14 个、[专服扩展](../../docs/audit/1.21/server-extras.lock.json) 5 个 | IA、文明、盗贼 1.0.0-1.21.1-alpha.1 |

Forge 的编译库由 GTCEu 内嵌，光影包只用于客户端。NeoForge 的 GTCEu 内嵌 LDLib、Configuration 和 Registrate。KubeJS 内嵌 Better Advanced Tooltips。这里使用 JEI，EMI 可选。格雷武库需另行联测。

NeoForge 基础锁记录一次选定的文件字节。GCYR 是本地构建的 0.2.9，其他五项来自对应版本的依赖制品。GCYR 重编译可能改变哈希。请从发布方取得对应文件，按原许可使用。现有锁只保证同一批文件可复核，仍需发布方提供本地构建产物和对应源码版本。补充包的获取方法见[运行检查](../../docs/audit/1.21/11-runtime-check.md)和[本地移植](../../docs/audit/1.21/13-local-ports.md)。

## 准备与复核

以下 PowerShell 示例假定已构建项目发布包，并把 NeoForge 三组依赖分别放在 `$incoming/host`、`$incoming/mods` 和 `$incoming/server-extras`。也可以用一个 `--source` 指向包含全部文件的发布目录。每个目标文件只允许一个来源。输入目录里其余文件会被忽略。

```powershell
$incoming = Join-Path $env:TEMP 'astra-neo-input'
$forge = Join-Path $env:TEMP 'astra-forge-check'
$neo = Join-Path $env:TEMP 'astra-neo-check'
$classes = @(
    '--require-class', 'cn/minerealms/ImmersiveAstra/rocket/S50ConstructionLedger.class',
    '--require-class', 'cn/minerealms/ImmersiveAstra/belt/vessel/VesselShift.class',
    '--require-class', 'cn/minerealms/ImmersiveAstra/belt/vessel/VesselFieldRecovery.class',
    '--require-class', 'cn/minerealms/astracivilization/bandfolk/ColonyMigration.class'
)
py -3 tools/release/prepare.py forge $forge @classes `
    --source forge/libs --source forge/build/libs `
    --source forge/astra-civilization/build/libs --source forge/astra-thief/build/libs
py -3 tools/release/prepare.py neoforge $neo @classes `
    --source "$incoming/host" --source "$incoming/mods" --source "$incoming/server-extras" `
    --source neoforge/versions/1.21.1-neoforge/build/libs `
    --source neoforge/addons/astra-civilization/build/libs --source neoforge/addons/astra-thief/build/libs
py -3 tools/release/prepare.py forge $forge --check @classes
py -3 tools/release/prepare.py neoforge $neo --check @classes
```

`--check` 仅读取锁、输出清单及目标目录。逐个核对文件名和 SHA-256，拒绝额外或缺失的 JAR。检查项目包的模组 ID、版本和压缩条目 CRC，核对主包的 Orekit 与七个 Hipparchus 库。示例中的四个类用于识别缺少本轮功能的旧构建。发布方应单独保存已验收的 `release.json`，接收方对照该清单。类存在只能证明文件包含相应实现，仍须通过实机验证。

## Forge 完整专服与 LWJGL

Forge 47.4.29 的独立专服启动参数缺少 `org.lwjgl`。完整组合内只有 AssimpLoader 的内嵌 `lwjgl-assimp-3.3.1.jar` 要求该模块。将对应平台的 LWJGL 3.3.1 核心和原生库放进独立专服的 `libraries/`，在启动参数的 `-p` 模块路径末尾加入两份 JAR，保留 `--add-modules ALL-MODULE-PATH`。原参数文件保留，启动时选用新副本。

下面的示例使用 Windows x64。将 `$server` 指向已安装 Forge 的独立测试目录，`$source` 可指向两份 JAR 所在目录，或包含各自散列子目录的 Gradle 缓存。脚本核对[库文件锁](forge-lwjgl.lock.json)中的 SHA-256，拒绝覆盖已有不同内容的文件。复核只读取已安装的文件。

```powershell
$server = Join-Path $env:TEMP 'astra-forge-server'
$source = Join-Path $env:GRADLE_USER_HOME 'caches/modules-2/files-2.1/org.lwjgl/lwjgl/3.3.1'
py -3 tools/release/forge_lwjgl.py $server --platform windows --source $source
py -3 tools/release/forge_lwjgl.py $server --platform windows --check
```

在专服目录内使用 Java 17，沿用原启动命令的 JVM 参数，将 `@libraries/net/minecraftforge/forge/1.20.1-47.4.29/win_args.txt` 换成 `@libraries/net/minecraftforge/forge/1.20.1-47.4.29/win_args-lwjgl.txt`。Linux 与 macOS 分别选 `--platform linux` 或 `--platform macos`，ARM64 追加 `-arm64`。这些平台使用冒号分隔模块路径和 `unix_args-lwjgl.txt`。按 Java 运行时架构选择原生库。

Windows 11 x64、Java 17.0.21.1、Forge 47.4.29 的 27 包独立专服已到达 `Done`，正常保存并退出。脚本在新临时目录生成的参数副本与该次实测参数逐字节一致。其他平台未实机启动。

## Forge 基础专服

IA 将 AssimpLoader 声明为[可选依赖](../../forge/src/main/resources/META-INF/mods.toml)。可单独准备 26 个包的基础专服进行启动、存档和基础玩法检查。

```powershell
$basic = Join-Path $env:TEMP 'astra-forge-basic'
py -3 tools/release/prepare.py forge $basic --profile basic-server --source "$forge/mods" @classes
py -3 tools/release/prepare.py forge $basic --profile basic-server --check @classes
```

基础专服省略 AssimpLoader，清单记录 `profile=basic-server`。缺少模型时，[超重型发射场](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/launch/gt/LaunchComplexMachine.java)返回 `no_model`，[高压火箭发射台](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvMeshData.java)的碰撞检查也无法通过。S-50 发运和模型碰撞需另用带 Assimp 的完整环境验收。NeoForge 使用独立的专服扩展锁。

## 独立安装与旧档验收

1. 在各自空目录安装表中加载器的专服，使用相应 JDK。将验证过的 `mods/` 放入新实例，使用加载器生成的启动脚本。首次启动前核对许可和测试配置，限制监听地址为本机。先使用新世界检查注册、配方和服务器日志。
2. 另建实例测试旧档。先在原版本正常停服，保留完整备份，记录地图版本、原模组与配置。仅在隔离测试目录中复制整个世界，保留维度、区域、实体、玩家、数据包和世界配置。用旧包核对测试点并记录箱内物品、站点、货权与船员。Forge 1.20.1 的 `DataVersion` 为 3465，NeoForge 1.21.1 为 3955。两份副本分别使用对应版本。
3. 曾用过 `gtca:space_elevator` 的世界先按[旧主控处理步骤](../../docs/research/58-replacements.md#接管时机与验证)清点或拆除旧主控。旧文明版观测台还需检查[旧 ID 冲突](../../docs/audit/1.21/16-unified.md)。旧 IP 世界按[维度清理流程](../../docs/16-independent-build.md#existing-world-metadata)先做只读预检。
4. 旧区逐项对照采空面、改建遗迹、容器和船籍，在新区域检查生成规则。核对站点绑定、库存、未结订单及获准和被拒的两名角色。正常 `stop`，确认保存和退出，重开后再次核对。对缺少某类数据的副本，另选含该数据的同版旧档。Forge 的[旧主带探针](../server_fixtures/docking/README.md#旧档和区块负载)仅覆盖特定测试世界。
5. 保存双端启动日志、清单散列和每个检查点的前后读数。遇到 Rhino 或 LDLib 专服拒载时按[诊断流程](../../docs/audit/server-dependency-diagnostics.md)核对类名、堆栈和依赖字节。若专服日志未执行矿簇探针，单独调用该脚本的 `client_loads` 与 `ldlib` 检查客户端加载问题。
