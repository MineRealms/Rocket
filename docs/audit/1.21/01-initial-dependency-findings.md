# 初期依赖调查摘要

> 本文合并 2026-12-12 的分组初查，只保留后来矩阵和联测没有覆盖的迁移提示。版本选型、实际加载结果和锁定制品以[版本矩阵](10-version-matrix.md)、[开发服复核](11-runtime-check.md)及[扩展联测](13-local-ports.md)为准。历史调查中的日期和候选版本不代表当前推荐版本。

## GTCEu 与支撑库

- GTCEu 7.x 到 8.x 的迁移不只是换依赖版本：注册、配方类型、材料数据和多方块 pattern API 都有破坏性变化。逐项按目标 JAR 的签名核对，不能照搬 1.20.1 API。
- GT 附属与 GTCEu 快照需成组锁定。GTCA 可选的 GTNN、KotlinForForge 和 Architectury 依赖关系，应以对应源码节点及锁文件为准；GTNN 对 KotlinForForge 有实际运行要求。
- Astra 的旧代码有 36 处 LDLib 调用点；目标环境使用第一代 API。纯 Java 的 Orekit、EvalEx 和 MixinExtras 不应仅因 MC 版本升级而盲目换版。

## 通用依赖与开发构建

- Minecraft 1.21.1 的 NeoForge 开发组合已有启动记录；早期 Forge 1.21.1 方案缺少可配套的部分依赖。平台选择先于逐项 API 移植。
- 旧 `dev-mods.gradle` 的重映射处理不能视为 1.21 可复用方案：JEI 内嵌 mezz_config、TerraBlender access transformer 通配符和 Mixin refmap 都需要以实际产物验证。当前准备脚本按锁文件直接校验 JAR SHA-256。
- Architectury 1.21 线不再提供 Forge 变体；Curios、TerraBlender 等版本区间也跨主版本变化。依赖范围需结合目标 NeoForge 版本重新核对。

## 航天、魔法及渲染候选

- 早期 GCYR `1.21.1-0.2.4` 结论已被 multiversion 0.2.9 本地联测取代。不要沿用旧类路径和可用性判断；以当前 GCYR 提交和扩展联测为准。
- TC4R 的可选神秘能源候选曾在注册阶段因缺少 `VisChannel` 失败，因此未纳入锁。基础组合采用官方 Botania 快照；不要同时安装相同 mod ID 的 Revived 实现。
- Iris/Sodium 是 Oculus/Embeddium 的候选替代，不等于 Astra 光影、渲染 mixin 或 GUI 已完成迁移验收。客户端结果仍需实机确认。

## Astra 迁移边界

- Java 代码清单、Mixin 目标、资源格式和内容缺口分别保留在[代码迁移清单](08-astra-code.md)、[资源迁移清单](09-astra-resources.md)与[平台迁移审计](07-platform-migration.md)。这些是待逐项处理的风险清单，不代表已完成迁移。
- 历史调查曾记录大量 GT、GCYR 和 Forge API 耦合；具体旧数量随当前工作树变化，不作为现状指标。迁移决策应基于当前源码与已验证平台。
