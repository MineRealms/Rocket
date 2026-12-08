# 独立分支任务：GTNN / GTCA 月球工业配方

## 交付范围

建议分支名 `feature/lunar-industrial-recipes`。仓库当前集成分支是 `master`，合并回该分支即可，不需要改名为 `main`。

任务是补充 **HV 月球体系的可选工业制造路线**。飞行、站点分区、维度交接、客户端、Blender 和任务存档由主线继续开发。本任务不改这些系统。

先读 `24-space-program-and-industry.md`、`29-player-stations-and-static-lunar-travel.md`，以及 `lunar/gt/LunarRecipes.java`。29 号是空间站最新架构；旧文档中的两端独立站不再是首登前置。

## 独占文件

Java 包根目录为 `forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/`。

- 新增 `compat/industry/LunarIndustrialRecipes.java`，普通配方注册代码。
- 新增 `compat/industry/IndustrialRecipeLookup.java`，只在确有重复时提取注册表查询。
- 新增 `docs/31-lunar-industrial-recipes.md`，实际材料 ID、来源、配方数量和验证记录。
- 新增独立的配方检查脚本或测试，文件名以 `lunar_industrial` 区分。

不要修改 `LunarRecipes.java`、`AstraGTAddon.java`、`ExampleMod.java`、公共语言文件、Gradle、Mixin 配置、飞行/站点代码。主线合并时负责加入唯一注册调用。

## 固定注册接口

```java
package cn.minerealms.ImmersiveAstra.compat.industry;

public final class LunarIndustrialRecipes {
    public static void register(
        java.util.function.Consumer<net.minecraft.data.recipes.FinishedRecipe> provider
    ) { /* register guarded alternatives */ }
}
```

配方 ID 统一使用 `immersiveastra:lunar_industrial/<provider>/<name>`，不得覆盖已有配方。允许依赖主线已存在的 `LunarContent`、`HvContent`，不要直接引用 GTNN / GTCA 类，使用受校验的 Forge 注册表 ID。

## 内容目标

完成 6 至 10 条有实际用途的可选配方，并列出从 GTM 原料开始的可达路径：

1. GTCA 硬铝等真实 HV 可得材料用于站体、对接组件、登月舱或返回舱的替代制造。现有 `c20_stage2_dural`、`lunar_transfer_stage_dural` 已存在，不再重复。
2. GTNN 现有化学产线能供应的材料用于密封、热防护、氧气吸收或生命保障组件。先核对真实注册 ID 和电压，不根据名称猜测。
3. 两个扩展同时安装时，可增加一条联合路线；应使用额外产线得到的材料换取合理耗时或产量优势，不能免费复制成品。
4. 燃料加工优先沿用 GTNN 已有产线，记录柴油、煤油、纯 RP-1、预混推进剂的区别；不要重建已有同配方，更不要把预混燃料当纯燃料再次配 LOX。

LV 无航天内容；MV 仅基础材料；HV 可制造 P-01 / L-10 / C-20 和首登所需硬件。HV 首登不能依赖 EV 电路、IV 机械臂、月球样本或尚未获得的任务证书。

可输出现有站体、地板、窗、`hv_life_support`、`hv_thermal_shield`、`hv_eva_kit`、`docking_collar`、`s0_station_frame` 等硬件。禁止制造 `lunar_sample`、`lunar_data`、`hv_crew_certificate`、`hv_vacuum_certificate` 或伪造带证明的任务物品。

## 本地参考

- GTNN：`H:/MinecraftMods` 下实际源码或 jar。已核对纯燃料 ID 有 `gtceu:kerosene`、`gtceu:rp_1_rocket_fuel`；`gtceu:rp_1_mixed_fuel` 是预混燃料。
- GTCA：`H:/MinecraftMods/GTCA`；已核对 `gtca:dural_plate`，相关高炉温度 2800 K，HV 可达。
- GTOCore：`H:/MinecraftMods/GTOCoreGithub`，仅作为内容设计参考；不增加 GTOCore 运行依赖或兼容入口。若复制资源或代码，保留来源和适用许可记录。

## 验收

1. 每条配方注明实际输入 ID、机器、电压、耗时、数量和上游可达性。
2. 缺少某项材料时整条配方跳过；不能把 null、air 或空流体交给 GT builder。
3. 配方输入数不超过实际 HV 机器的槽位限制；输入/输出没有循环增殖。
4. 至少验证 GTM+GCYR、再加 GTNN、再加 GTCA、三者俱全的配方注册差异。这里只检查可选配方，不要求启动无 GCYR 环境。
5. 编译通过，提供含 GCYR 的专服配方注册冒烟日志；不要把编译通过写成已跑完登月流程。
6. 提交分支和简短合并说明，列出主线只需补的一行注册调用。

建议使用独立 clone 或 worktree，避免和当前开发目录共用生成物及测试存档。
