# Rocket 双版本第一阶段 · 2026-12-13

构建入口和玩法见 [multiversion](../../../multiversion/README.md)。此次测试在本机通过离线缓存完成，未验证空缓存下载。Forge 和 NeoForge 使用不同运行目录。

| 验证 | 结果 |
| --- | --- |
| Forge 1.20.1 | 原工程 build 通过，飞行 176757 项、天体 2076 项、进度 157 项断言通过，电梯碰撞 4 个场景通过 |
| NeoForge 1.21.1 | build 通过，六种飞行模拟经过跨维快照恢复后全部着陆 |
| GCYR 开发服 | 使用锁定的模组及服务端扩展，6 次发射，12 次实体跨维，6 次回收。重复回收被拒绝，第 2 种 IV 回收后才取得资格 |
| GTCEu | 实际查询得到 38 个 immersiveastra 配方 ID，见下方。未逐个运行 GT 机器 |
| 客户端 | 标题画面测试层调用实际物品渲染器，32 个物品，无缺失模型。见[截图](rocket-items.png) |

服务端使用 FakePlayer 和额外实体 tick 加速测试。区块加载跨越多 tick，探针会等待目标维度能按 UUID 查到实体。首次在跨维后立即查询时未取到实体，改为等待后通过。日志仍有 Rhino 探测客户端类时触发的专服报错，未阻止启动、测试或关服。服务端验证后调整了套件、引擎和燃料桶的图标，重新构建并测试客户端。

未覆盖正常时速长期运行、飞行中重启服务器、真人驾驶、亚尔夫海姆实际传送、缺少可选模组的组合和旧存档升级。客户端物品检查不覆盖世界内火箭观感。

## 开发服输出摘要

```text
ASTRA_RECOVERED P01 CHEMICAL transfers=2
ASTRA_RECOVERED L10 CHEMICAL transfers=2
ASTRA_RECOVERED L10 THAUMIC_EV_V1 transfers=2
ASTRA_RECOVERED L10 STARLIGHT_EV_V1 transfers=2
ASTRA_RECOVERED L10 THAUMIC_IV_V1 transfers=2
ASTRA_RECOVERED L10 STARLIGHT_IV_V1 transfers=2
ASTRA_RECIPE immersiveastra:assembler/arcane/alfheim_navigator
ASTRA_RECIPE immersiveastra:assembler/arcane/seal
ASTRA_RECIPE immersiveastra:assembler/arcane/starlight_engine_ev
ASTRA_RECIPE immersiveastra:assembler/arcane/starlight_engine_iv
ASTRA_RECIPE immersiveastra:assembler/arcane/starlight_focus
ASTRA_RECIPE immersiveastra:assembler/arcane/starlight_focus_industrial
ASTRA_RECIPE immersiveastra:assembler/arcane/tank_panel
ASTRA_RECIPE immersiveastra:assembler/arcane/thaumic_engine_ev
ASTRA_RECIPE immersiveastra:assembler/arcane/thaumic_engine_iv
ASTRA_RECIPE immersiveastra:assembler/arcane/thaumic_injector
ASTRA_RECIPE immersiveastra:assembler/hv/ground_article
ASTRA_RECIPE immersiveastra:assembler/hv/l10_kit
ASTRA_RECIPE immersiveastra:assembler/hv/l10_payload
ASTRA_RECIPE immersiveastra:assembler/hv/l10_stage1
ASTRA_RECIPE immersiveastra:assembler/hv/l10_stage2
ASTRA_RECIPE immersiveastra:assembler/hv/p01_avionics
ASTRA_RECIPE immersiveastra:assembler/hv/p01_engine
ASTRA_RECIPE immersiveastra:assembler/hv/p01_kit
ASTRA_RECIPE immersiveastra:assembler/hv/p01_recovery
ASTRA_RECIPE immersiveastra:assembler/hv/p01_tank
ASTRA_RECIPE immersiveastra:assembler/hv/pv_cell
ASTRA_RECIPE immersiveastra:large_chemical_reactor/arcane/thaumic_propellant_essentia
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/l10/kerosene
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/l10/light_fuel
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/l10/rp_1_rocket_fuel
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/l10/starlight_ev
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/l10/starlight_iv
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/l10/thaumic_ev
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/l10/thaumic_iv
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/p01/kerosene
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/p01/light_fuel
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/fuel/p01/rp_1_rocket_fuel
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/static_fire/kerosene
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/static_fire/light_fuel
ASTRA_RECIPE immersiveastra:large_chemical_reactor/hv/static_fire/rp_1_rocket_fuel
ASTRA_RECIPE immersiveastra:laser_engraver/hv/guidance_analysis
ASTRA_RECIPE immersiveastra:mixer/arcane/starlight_propellant
ASTRA_RECIPE immersiveastra:mixer/arcane/thaumic_propellant
ASTRA_PROBE_PASS
```
