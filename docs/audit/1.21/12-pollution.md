# Pollution 直接依赖复核 · 2026-12-12

> 这是移植前的源码审计。后续已构建并运行 NeoForge 开发版，见[第 13 组](13-local-ports.md)。

核对 [MineRealms 源码 e2a6b8b](https://github.com/MineRealms/Pollution-Unofficial-1.20.1/tree/e2a6b8b4f04f48adac73a6187eaeee193482146d) 与 Rocket 现有 Pollution JAR 的 mods.toml，两者直接依赖 ID 和必需标志一致。下表排除 Minecraft 和加载器。联测指在 [GCYR 组合](11-runtime-check.md) 内加载，Pollution 本身未移植。

| 1.20.1 运行声明 | 依赖 | 1.21.1 结果 |
|---|---|---|
| 必需 5 | TC4R、星辉、GTCEu、Curios、TerraBlender | 5 项均已加载，新节点需重设版本范围 |
| 可选 8 | JEI、KubeJS、官方 Botania、AE2、GCYR、禁忌魔法、污秽魔法、神秘工匠 | 已加载，跨模组配方尚未核验 |
| 可选 1 | GTNN | 仅核源码。9 个 Java 文件直接导入 GTNN 类型，需提供编译依赖或隔离联动 |
| 可选 1 | 神秘能源 | 旧构建仅 compileOnly 20711，当前测试候选与 TC4R 20795 冲突 |

## 神秘能源独立复现

在原联测组合额外加入[附属仓库](https://github.com/thaumcraft-port/thaumcraft-addons/tree/main/mods/1.21.1)的 `thaumicenergistics-1.21.1-neo-2.4.18-alpha.jar`，SHA-256 为 `b270a26ccf3707308c8a03252d47af98543338c94a1370c00c984a94c71b071c`。包内声明 `tc_energy 2.4.17-alpha`。服务端未到 Done，RegisterEvent 阶段报 `ClassNotFoundException: dev.tc4port.thaumcraft.api.aspect.VisChannel`。仅此候选实测失败，保留原锁文件。旧 1.20.1 构建脚本亦明确排除旧神秘能源运行包。

## 移植工作

按 src/main/java 的非静态、非通配符 import 去重，与目标 JAR 中的完整类名比较。类路径不匹配可能源于改名、搬包或删除，未核对方法签名。363 个 Java 文件中 107 个包含 Forge 包引用，5 个包含 @Mixin(。

| 目标 | 旧类名未命中 / 已查 | 示例 |
|---|---:|---|
| TC4R | 1 / 36 | 7 个文件导入 VisChannel，包括 TC4RBridge 和 VisHatchMachine |
| 星辉 | 10 / 16 | SkyHandler、IConstellation、LiquidInfusion |
| GTCEu | 41 / 135 | Material、ChemicalHelper。旧下限 7.5.3 高于联测的 7.5.2 |
| Botania | 2 / 7 | BotaniaForgeCapabilities、BotaniaFlowerBlocks |
| KubeJS | 4 / 6 | KubeJSPlugin、EventJS |
| GCYR | 1 / 1 | GCYRRecipeTypes 已移至 common.data.recipe |
| JEI | 1 / 16 | FluidHelper |
| Curios | 0 / 5 | 旧版本约束 [5.14.1,6) 不接受 9.5.1 |

TerraBlender 旧范围 [3.0.1.10,4) 也不接受 4.1.0.8。旧构建另有 LDLib、Registrate、Rhino、Patchouli、GuideME 等支持库，已在新版组合加载。旧构建 runtimeOnly 的 Architectury 尚未联测。GTCA 和 AssimpLoader 不属于 Pollution 的直接前置。
