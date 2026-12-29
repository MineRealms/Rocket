# 专服客户端类加载与原生矿簇冶炼诊断

2026-12-29。按 Forge 1.20.1 的 `auditDocsF.log` 和 NeoForge 1.21.1 的 `auditDocsN.log` 复核。检查范围为这两次启动的日志、对应依赖的配方文件及字节码。Forge 12 项必测通过，NeoForge 到达 `Done`。这两次启动的结果不代表四种矿簇都已实炼。

## 复查方法

从仓库根目录运行以下命令，换用实际日志和依赖路径。工具读取已有文件，使用 JDK 的 `javap` 检查指定方法。若日志出现未匹配的错误、IA 扫描对象或不同的配方定义，检查会失败。

```powershell
py -3 tools/diagnose_server_dependencies.py auditDocsF.log auditDocsN.log --ldlib ldlib-mc1.21.1-1.0.35.a-neoforge.jar --javap 'C:/Program Files/Java/jdk-21/bin/javap.exe'
```

修复前可使用初始专服日志。修复后使用跑完 `auditfixes` 的 Forge 日志，工具会检查四个配方的实测标记。仅缺少报错而没有测试结果时不会判定通过。

Forge 默认读取 `forge/libs` 的 TC4R 20772 与 GTCEu 7.5.3，可用 `--tc` 和 `--gt` 指定其他路径。两包与本次联测目录的对应文件 SHA-256 一致。NeoForge 的 LDLib 路径见日志第 28 行。

| 依赖 | SHA-256 |
| --- | --- |
| TC4R Forge 20772 | `70fe635919da8c06eb6e4a16ad3d8e95df8db295fe572dfd9471f28e37f97d83` |
| GTCEu Forge 7.5.3 | `d6560d8b695828a763389d3f45e0210ef70c1892c7b1633ac458544905df1a0d` |
| LDLib NeoForge 1.0.35.a | `6e95c29c650884b248038f45f086c6f6bd54fcc2a4ae9cf1034a4080ebaea052` |

## 客户端类加载

| 日志 | 拒绝加载次数 | 触发位置 |
| --- | ---: | --- |
| Forge 第 178–194、448–463 行 | 12 | Rhino 两轮反射扫描 GTCEu 的三个物品或方块类及 LDLib 的三个控件类 |
| NeoForge 第 91–895 行 | 23 | LDLib 初始化时扫描 23 个配置访问器 |
| NeoForge 第 900–930 行 | 9 | Rhino 反射扫描 GTCEu 的流体、物品、方块和 LDLib 控件，两个控件各有一次重试 |

NeoForge 的 23 条堆栈都经过 `LDLib.<init>`、`CommonProxy.init`、`AnnotationDetector.<clinit>`、`scanClasses` 和 `checkNoArgsConstructor`。静态初始化扫描 `ConfigAccessor`。在 `checkNoArgsConstructor` 中，普通注册注解分支未命中后，偏移 39 的 `instanceof LDLRegisterClient` 触发客户端注解解析，专服拒绝加载。该路径可从 LDLib 自身初始化和字节码直接定位。

Rhino 记录了被扫描的类名和加载异常，缺少完整调用栈。可以定位到反射动作，尚不能确认最早发起反射的脚本或调用者。上述日志均未出现 IA 的扫描对象或调用栈帧。

## Forge 原生矿簇冶炼

`auditDocsF.log` 第 493–496 行分别报告铜、锡、铅、银的转换输出为空。TC4R 包内 `data/thaumcraft/recipes/compat/native_<metal>_cluster_smelting.json` 使用 `thaumcraft:common_metal_smelting`，每个矿簇对应两个 `forge:ingots/<metal>` 金属锭，有非空标签条件、200 刻耗时和 1 点经验。

1. `CommonMetalSmeltingRecipe.getResultItem` 通过 `CommonMetalRecipeOutput.Tagged.resolve` 查询注册表和标签。查询没有可用物品时返回空栈。
2. `GTRecipeType.toGTrecipe` 从内置注册表构造注册表访问对象，向配方查询结果并调用 `GTRecipeBuilder.outputItems`。
3. `outputItems` 在空栈时调用 `missingIngredientError`。日志中的模板与该方法一致，方法在添加产物前返回。

## 复现与修复

Forge 1.20.1 的隔离专服在注册完成后检查了四种实际输入。原版熔炉查询和此时重新调用 GT 转换器都返回两锭，但启动时生成的电炉索引找不到对应产物。NeoForge 使用另一份 TC4R 配方数据，未见这四条转换错误。

[Forge 电炉兼容](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/mixin/launch/ClusterSmeltingMixin.java)只处理上述四个原配方 ID。只有原结果仍为空、配方类型及标签匹配且声明产量仍为两锭时，才给 GT 创建临时代理。铜用原版锭，锡、铅、银用 GT 锭。保留原料、分类、经验和耗时。无 TC4R、固定输出、数据包改量或 API 不匹配时保留原路径。

用 [电炉索引测试](../../tools/server_fixtures/orbital_freight/fixture/ClusterSmeltingProbe.java) 随 `auditfixes` 重跑。服务器记录 `IA_CLUSTER indexed furnace outputs matched 4 present recipes`，四个索引产物均与熔炉结果一致。测试检查配方查询和产物，未实测机器长期耗电。Rhino 和 LDLib 的专服加载提示仍独立跟踪。
