# Immersive Astra 仓库工作约定

此文件适用于仓库根目录及全部子目录。主代理、子代理和受委托的外部工具都要读取。任务开始时先确认当前分支、工作区改动、受影响的加载器和可用工具。遵守平台与用户指令，发现冲突时说明具体原因。

## 任务分配

- 默认优先选择 GPT 6.3 Astra。先查平台实际提供的模型、推理档位和调用权限。下列名称是项目偏好，不能据此宣称已经切换模型。
- **渲染代码和图形绘制必须由 Astra 以 XHIGH 或更高档位负责。** 包括渲染器、着色器、光照、材质绘制、模型美术和 GUI 视觉。此要求同样适用于修改、返工和委托。无法满足时说明缺少的能力，先做独立的调研、测试或非图形逻辑，等用户指定替代方案。不得让其他模型代写再交给 Astra 签字。
- 在允许委派时，按任务复杂度选用 SOL、TERRA 等子代理处理玩法、数据、兼容层、测试和审查。划清文件范围、预期行为和验证方式，由主代理集成并核验结果。
- 用户授权接入外部 Agent 时优先旗舰模型，例如 Gemini Neon、Claude Fable 5.2、Claude Opus 5.5。GLM、DeepSeek、MiMo、HY4 等优先作为子代理做网络检索、轻量浏览、资料归纳和初步分析，不承担重型实现、核心架构或最终验收。外部模型也受图形任务限制。只发送完成工作必要且允许共享的内容，勿上传凭据、私有存档或未获授权的源码。
- 多步骤任务每完成一项就用中文向用户说明做了什么、如何验证、结果和遗留问题。耗时测试报告实际进度。最终给出可定位的文件、命令、证据、提交和推送分支，明确哪些项目未测。

## 双版本同步开发与验收

- **Forge 1.20.1 和 NeoForge 1.21.1 同等优先。** 主模组和各子模组的新功能、修复与重构都要在同一任务内同步推进。除非用户明确限定版本，不得只交付一端，把另一端留到以后移植。
- 开工先对照两端已有能力，列出玩家能执行的操作、预期结果和失败条件。分派子任务时明确两端的实现与验证责任。发现本次涉及的能力已有落差，按功能更完整且正确的一端补齐，禁止删减已有能力来追求一致。
- 优先通过 Stonecutter 和共用源码复用玩法逻辑与资源。加载器接口可以不同，玩家可用的功能、解锁条件、权限、消耗、存档行为和操作结果应一致。不能只对比注册数量或类名。例如 NPC 工厂托管要在两端都能从缺货触发派工，完成加工、交付和库存核对。
- 交付前用同一组场景分别构建和验证两个版本，按下文要求执行服务端冒烟和适用的客户端实测，逐端报告结果。仅一端出现的缺陷也要在另一端验证相同行为。若依赖缺失或平台限制确实阻塞，列明受影响能力、原因、已尝试的方案和未验证项，标记为未完成。

## 大型机器

- 两个版本新增或重做的大型机器统一使用 GTCEu 原生多方块控制器和结构判定。主控、仓口、总线和结构预览共用布局。连续生产优先使用 GT 配方逻辑。发射、泊位、跨维运输等操作保留原来的任务和权限判定，由 GT 结构提供实际能源和物料。
- 按工艺配置能源输入仓或动力输出仓、维护仓、物品总线和流体仓。遵循 GT 维护开关，校验电压、数量和流向。使用与实际机壳一致的连接纹理，给控制器制作独立 32×32 状态面板和对应 PBR 图层。只读终端、传感器、手持工具和小型独立设备可以保留。
- 验证成型、拆仓、停电、堵塞、存档恢复及两版客户端仓口实际外观。涉及旧结构时安排存档迁移，保留既有物品、库存、授权和在途任务。现有缺口见[大型机器清单](docs/audit/gt-facilities.md)。

## 代码和资产

- 共用逻辑和资源优先放在 `common/src/main`。Forge 1.20.1 适配在 `forge/`，NeoForge 1.21.1 适配在 `neoforge/`。先检查 Stonecutter 配置和实际源码集。注册、存档、配方、语言键与网络字段有改动时核对两端差异。可选模组缺席时仍须可启动。
- 目录职责补充：`common/bandfolk` 是文明附属跨端共享源码；NeoForge 文明与盗贼附属是独立 Gradle 工程，源码在 `neoforge/addons/<附属名>/`，不要放进主模组 `neoforge/src`。
- 专用服务器不得加载客户端类。客户端负责展示，权限、消耗、库存和持久化由服务器校验。改动生成内容时找到源模板或生成器，连同所需产物一起验证。
- **新建方块、物品及模型的基础材质默认使用 32×32 像素**，每个独立贴图单元按此规格绘制。动画保持单帧尺寸。已有图集、GUI、特殊 UV 和用户指定规格按实际布局处理并注明原因。16× 资源包单独维护，不覆盖默认资源。按材料添加克制的纹理细节，检查 UV、透明边缘、PBR 通道和远处缩小显示。
- **未经用户明确授权，禁止调用扩散生图模型**，包括本地、云端、插件和通过子代理间接调用。允许原创手绘、程序绘制、Blender 建模烘焙和游戏实拍，仍须遵守 Astra 分工。需要保留可复现的美术源文件或脚本。

### 共享 NPC 模板与生成源码

- 许多 `storage/Npc*.java` 不直接存放在源码目录，而是由 `forge/gradle/shared/*.java.template` 生成：Forge 由 `forge/gradle/npc-storage-lids.gradle` 生成；NeoForge 主模组由 `forge/gradle/npc-food-neoforge.gradle` 生成到 `npcFood`；NeoForge 文明附属由 `npc-food-neoforge.gradle` 加上 `neoforge/addons/astra-civilization/gradle/neo-civilization-storage.gradle` 共同生成。源码在 `build/generated/sources/` 下，**禁止直接改 `build/` 里的生成 `.java`**（下次生成即被覆盖），必须改 `.java.template`。
- 新增或移动模板时必须同步登记各生成脚本的 `include` 白名单以及 `neo-civilization-storage.gradle` 里的 `elsewhere` 去重列表。漏登记会漏生成或被两个任务重复生成同名类；错分组会缺少对应的 NeoForge 字符串替换规则。
- 模板靠 Gradle `filter` 字符串替换适配 NeoForge（例如把 `NpcCombat.canSee` 替换成 `NpcAidMemory.canSee`）。改模板里的方法调用或 API 写法前，必须检查三套脚本里对应的 `.replace(...)` 是否仍能命中；模板方法签名变更后确认 Forge 主模组、Forge 附属、NeoForge 主模组、NeoForge 附属四个目标的桥接类（如各端 `NpcAidMemory`）都有同名方法。
- 清理共享源码用 `Sync` 任务，不要退回普通 `Copy`：换分支或删模板后，普通 Copy 会把已删除的旧类留在生成目录里继续参与编译。`NpcMedicine` 与 `NpcStorageLids` 在 NeoForge 主模组、文明附属里仍有手写维护副本，改对应模板逻辑时一并核对这些手写文件。

### 代码与数据规范

- 文本文件统一 UTF-8。代码改动保持聚焦、最小必要，注释只解释不直观的约束和原因，不写客套话或道德提示。不要为绕过编译失败随意加反射、通配强转或 `catch (Throwable)` 吞异常。
- 物品与持久化：1.21 存档读写必须走 `level.registryAccess()` 或实体/存档提供的 `HolderLookup.Provider`，不能用内置静态注册表 provider 去存附魔物品（动态注册表缺键会崩）。改持久化键名（如 `WorkOrder` 迁移到 `CrewOrder`）要保留旧字段读入转换与“保存两次后只剩新格式”的验证；写回物品 `CUSTOM_DATA` 要覆盖完整旧根节点，避免残留旧键。
- 权限与副作用：搬运、借用药品、取用补给必须过领地/权限检查（如 `Habitats.mayModify`）；交互被拒绝、权限不足或条件不满足时不得扣物品、座位或燃料；拾取掉落物尊重原版 `Owner`；跨维度召回/传送落点必须使用目标维度的寻路和方块上下文，不能拿来源维度判断。

## 运行与调试

从仓库根目录运行。Windows 可先用 `.\ia.bat help` 检查入口。依赖和 JDK 以当前分支的 Gradle 配置为准，禁止把个人盘符、代理、密钥和本地缓存路径写入项目默认配置（可通过环境变量 `JAVA_HOME`、`JAVA17_HOME`、`ROCKET_JAVA_HOME` 指定本机 JDK）。

**Gradle wrapper 不在仓库根目录**：根目录只有 `ia.bat`，没有 `gradlew.bat`；wrapper 位于 `forge/gradlew.bat` 和 `neoforge/gradlew.bat`。NeoForge 附属工程在 `neoforge/addons/`，该目录**没有 `gradlew.bat`**，要在 `neoforge/` 下用 `.\gradlew.bat -p addons ...` 调用（wrapper 在 `neoforge/`，Gradle 工作目录/构建目录在 `neoforge/addons/`）。

**Stonecutter 布局**：Stonecutter 根项目 `:` 只是容器，激活子项目是 `:1.21.1-neoforge`（Forge 节点为 `:1.20.1-forge`）。子项目目录与构建目录都在 `neoforge/versions/<节点名>/`（`build/` 也在其中，**不是** `neoforge/build/`）。跑主模组 Gradle 任务写 `:1.21.1-neoforge:compileJava` 或 `:1.21.1-neoforge:runClient`，不要写成根任务 `:compileJava`。Stonecutter 启动器使用 JDK 21；Forge 1.20.1 的 Java 工具链为 17；跨 Stonecutter 调用 Forge `build`（`neoforge/forge.gradle`）会从环境变量 `JAVA8_HOME`、`JAVA17_HOME`、`JAVA25_HOME` 汇总 `org.gradle.java.installations.paths`。

| 场景 | 入口与检查 |
| --- | --- |
| 构建 | `.\ia.bat forge`、`.\ia.bat neoforge` 或 `.\ia.bat build`。跨端改动验证两套目标 |
| 无界面专用服 | `.\ia.bat server` 调用 Forge `:runServer`，配置已传入 `--nogui`。默认目录为 `forge/run-server`，先确认是测试实例 |
| 舱段专项 | 在 `forge/` 运行 `.\gradlew.bat -I gradle/cabin-test.gradle :runGameTestServer --no-configuration-cache`，使用独立的 iacabin 测试世界 |
| 实机 | `.\ia.bat client` 启动 Forge 开发客户端。`.\ia.bat shaders` 用于已配置的光影测试环境。NeoForge 客户端用 `neoforge/` 下的 `:1.21.1-neoforge:runClient` 并检查运行依赖 |
| 展示 | 用实机截图，或用 [MineRealms/Director](https://github.com/MineRealms/Director) 录制短片。连续动作、运镜、跨维度和动画优先录像 |

1. **先检查平台是否提供 SKYDIVE**，可用时优先使用其游戏操作能力。按平台实际工具清单确认，不臆造接口。实时调试优先使用 [MineRealms/RosettaRemoteDebugBridge](https://github.com/MineRealms/RosettaRemoteDebugBridge)，在受控开发实例内编写短小 Java 脚本，布置场景、触发行为、读取状态和断言。先核对当前版本和加载器是否支持。
2. Rosetta 无法完成的操作用 **Computer Use** 在真实游戏界面完成，例如菜单、按键或视觉检查。只操作目标测试窗口，保留玩家正在使用的会话。测试脚本、调试桥及远程控制配置不得进入普通存档或发行包。调试端口限本机，结束后卸载临时脚本并恢复设置。
3. 使用独立测试目录、测试账号和副本，避免写入玩家原档。先检查可用内存和并发实例，必要时串行执行。不得用删除存档或无关改动来规避失败。

### Windows / PowerShell 踩坑

- 系统 PowerShell 默认按 ANSI/GBK 解码，直接 `Get-Content` 读 UTF-8 中文会显示乱码。读取用 `Get-Content -Encoding UTF8`（首选内置 read 工具），写回同样指定 UTF-8；一旦终端输出乱码，**不要把乱码字符串复制回源码或文档**。
- PowerShell 调用 `gradlew.bat` 时，`-Dkey=value` 这类含点的参数不加引号会被拆成任务路径，报 `Cannot locate tasks that match '.smoke.repo=...'`。必须写成单参数并加引号：`'-Dia.smoke.project=:1.21.1-neoforge'`。经 Python `subprocess` 调脚本时无此问题。
- `Select-String -Path neoforge/*.gradle` 这类通配符会匹配到同名目录 `.gradle` 并抛 PermissionDenied。先用 `Get-ChildItem <目录> -Filter '*.gradle' -File` 过滤文件再传 `-Path`。递归搜索源码务必排除 `build/`、`.gradle/` 和巨大的 `.local-cache/`，否则扫描几分钟不返回，发现挂住应及时终止后台任务。

### Forge 实时调试示例

在已配置的开发环境里，将 `ROSETTA_LIBS` 指向本机 Rosetta 构建产物目录。确认目录内有与项目版本匹配的桥接 jar。下面的命令分两次执行，后两条在客户端进入测试世界后从另一个终端运行。

```powershell
.\ia.bat client "-ProsettaBridgeDir=$env:ROSETTA_LIBS" "-PquickPlay=IA-Test"
py tools/flight_probe.py ping
py tools/flight_probe.py exec tools/probes/client_state.java
```

`IA-Test` 代表预先准备的测试副本。使用自定义实例时，通过 `ROCKET_BRIDGE_TOKEN_FILE` 指定令牌文件路径，通过 `ROCKET_BRIDGE_PORT` 指定端口。不要打印或提交令牌。执行前阅读脚本，只在本次测试目标上使用。脚本是 Java 方法体，按功能替换示例。详见 [调试客户端](tools/flight_probe.py)。

## 验收与交付

- **每项任务完成后运行 headless 服务器冒烟测试**。同批改动可在同一实例逐项验证并分别记录。确认服务器启动完成，核对受影响的注册、配方和日志，执行最小玩法闭环和一个失败分支。涉及持久化时保存、重载并检查。正常使用 `stop` 退出，确认保存和退出状态。专项 GameTest 另记录通过数和失败项。
- **涉及客户端类或可见内容的改动必须启动游戏验证，并保存截图或 Director 短视频。** 包括 GUI、输入、资源、模型、动画、粒子、材质与光影。画面相关改动对比普通渲染和 RocketFlow。注明版本、场景、复现步骤和证据路径。编译、脚本返回成功和离线预览都无法代替实机验证。核对本次日志、崩溃报告和实际进入世界的证据。Forge 即使停在模组加载错误界面，关闭窗口后 Gradle 也可能返回成功。
- 若缺环境或运行失败，记录具体阻碍、尝试过的修复和未覆盖范围。不要把未启动、只编译或只验证一个版本写成全通过。
- 提交前确认 `git status`、`git diff --cached --check` 和暂存清单。保留无关工作，不提交日志、实例、录像、个人配置、缓存或凭据。仅在用户要求时推送，核对目标远端、分支和提交哈希，禁止擅自强推。

### 测试与冒烟踩坑（实测总结）

- 并行与分片工具入口是 `tools/server_fixtures/smoke/` 下的 `run.py` 与 `gametest.py`（用法见该目录 README）。`gametest.py --loader neo` 每次启动前会**清空测试实例 `mods/` 下的旧 jar** 再拷入本次 shard jar 和 `--mods` 参数；测 NeoForge 主模组（`--project :1.21.1-neoforge --namespace immersiveastra`）时 GTCEu、KubeJS、Rhino JAR 必须显式通过 `--mods` 传入，否则 FML 直接因缺 `gtceu` 依赖拒绝加载。
- **FML legacyClassPath 与 jarJar 坑**：ModDevGradle 在 prepare 阶段把 classpath 写进 `build/moddev/<run>LegacyClasspath.txt`，格式是**一行一个 jar 绝对路径**（不是分号连接）。在 JavaExec `doFirst` 里改 `task.classpath` 不会写进这个文件，`RunModel` 也没有 `additionalRuntimeClasspath(...)` 方法；`write<Run>LegacyClasspath` 与 `prepare<Run>Run` 的执行先后还可能让追加被覆盖。可靠做法是在 `run<Name>` 任务的 `doFirst` 里直接按行追加该 txt（`neo-addon.gradle` 已用此法为 smoke 运行补入 `orekit`/`hipparchus`）。
- 主模组的 `orekit` 和 `hipparchus-*` 通过 `jarJar` 打进发布 JAR，非打包 smoke/GameTest 运行如果只按普通 mod jar 加载会先后抛 `NoClassDefFoundError: org/hipparchus/geometry/Point` 和 `org/orekit/data/DataProvider`。本地调试运行不要靠往 `mods/` 塞纯库 jar 解决（FML 只加载带模组元数据的 jar），要放进 legacy classpath。
- **禁止边跑游戏/测试服边构建同一工程**：测试服直接读取 `build/classes` 与共享生成目录，运行期间执行 `compileJava`、换分支或另一次构建清理共享输出，会触发偶发 `NoClassDefFoundError`（历史 `BeltNavigation` 崩溃即由此而来）。串行顺序是：先构建完成（确认日志 `BUILD SUCCESSFUL`）→ 再启动测试实例 → 测试进程完全退出后再改代码/编译。
- **C 盘临时目录红线**：Gradle 写依赖解析临时文件到 `~/.gradle/.tmp`（通常在 **C 盘**），改 `TEMP` 环境变量不会把它移到 H 盘；同时启动多台专服前至少保证 C 盘有数 GB（建议 ≥4 GB）空闲。磁盘不足或内存紧张时一律降低 `--shards` 串行跑，测试目录放在 H 盘 `.local-cache/` 下。
- **日志噪音 vs 真实崩溃**：LDLib 报 `LDLRegisterClient ... invalid dist DEDICATED_SERVER`、Rhino 反射 `GuiGraphics`/`ItemColor` 失败，以及未装 GCYR 时 Mixin 找不到 `argent_matter/gcyr/...` 类，都是已知非致命噪音（见 DEP-01）。排查失败只看首个非依赖噪音的 `Caused by`、`Exception caught during firing event` 和 `LogTestReporter` 汇总，不要用噪音解释失败或当作“全通过”。
- **GameTest 夹具卫生**：`gametest.py` 已统一平坦世界、固定种子 `level-seed=1`、批次前等区块加载、批次设白天、批后清实体/容器/强制区块、同批最多 16 项。新写测试必须自己布置场地、等待目标区块实体 ticking 后再断言，并清理自己建的方块与容器，不得依赖其他批次留下的资源，也不得假设没有跨批次干扰（历史上盗贼偷走邻批箱子就导致过误判）。`--test-moon` 只是平坦 `gcyr:luna` 预设，只验证身份/工单/生命保障，不能证明自然地形生成。
- 单次偶发失败重跑变绿不等于根因消失（如未定位的 `redirectIntactBillBeforeTicketOnly`），保留记录并标注基线，禁止靠放宽游戏规则或删断言来消绿。写测试数字必须注明 commit、套件范围和耗时；不同基线的数字（如文明 `146/146` 与全量套件）不可混为一谈。

### 交付与文档同步

- 提交前用 `git status --short` 核对暂存范围：`.gitignore` 只忽略 `**/build/`，不匹配 `forge/build-xxx/` 这类带后缀的构建产物目录；仓库里可能留有旧会话的未跟踪简报和目录，不擅自删除他人未跟踪文件，也不要把它们顺手提交。文档引用测试日志路径时写仓库相对路径（如 `.local-cache/smoke/...`），不要写本机绝对盘符路径。
- 修复代码行为、生成链路或测试脚本入口后，同步检查 `docs/audit/`、`TODO.md` 和对应 README 里引用的旧行数、旧结论和旧 commit 基线，防止文档继续宣称“未对齐”而代码早已修好的情况。

本文件是项目规则的维护入口。变更时同步检查以下次级入口摘要，保持其中的红线提示与这里一致：
`CLAUDE.md`、`GEMINI.md`、`.clinerules/immersive-astra.md`、`.cursor/rules/immersive-astra.mdc`、`.windsurf/rules/immersive-astra.md`、`.roo/rules/immersive-astra.md`。
