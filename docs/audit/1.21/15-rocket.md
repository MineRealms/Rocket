# Rocket 1.21.1 本体迁移与联测

基线为 Rocket 的 1.20.1 主线提交 `60713c7`，新实现位于 `feature/stonecutter-1.21.1`。使用 [Stonecutter 构建与操作说明](../../../multiversion/README.md)。[最初的无人飞行验证](14-rocket.md)仅记录历史阶段。

## 实现范围

| 系统 | 1.21.1 实现 | 本次证据 |
| --- | --- | --- |
| 发射与推进 | LP-0/1/2、GT 加注、控制台、C-20、试车、神秘和星辉 EV/IV、个人飞行证明 | 专服通过基础发射台、拒绝条件、回收和跨维度测试。GT 流体加注全链尚未以生存玩家走完 |
| 重型火箭 | 独立实体、分级、逆推、姿控、货舱、舱内活动 | 正常路径和中途读档回归，未实测多人驾驶 |
| 空间站 | S-0、三层甲板、十种工业模块、节点与货舱、气闸、照明与调光、团队权限、重力 | 专服施工及成型、舱门密封与移除、对接和地月转移。成型使用创造施工，未逐台跑满加工周期 |
| 轨道研究 | 星辉液转电池、TC4R 魔力要素转站点绑定的返回物品 | 整合服验证星辉液桶、空桶和真空加成。TC4R 仅核对接口签名 |
| 天体和环境 | DE430、站体日照、轨道天空、真空、栖息地、地形工程、灌溉和公民服务 | 算法测试和服务端加载，未完整验证光影及全部环境机器 |
| 月球 | 母站轨道限制、着陆器、舱外活动、采样、离心、研究与返航 | 已验证母站地月往返。未实测玩家月面出舱至重新登站全过程 |
| 太空电梯与采矿 | 施工、整塔与矿机渲染、能源中继、客货运输、分级矿脉 | 编译、资源解析、配方加载。未实测长距离输送和能源吞吐 |
| 遥测 | GT 控制器、光伏、任务数据面板 | 服务端注册及客户端物品渲染。尚未做多人订阅压测 |

## 最终开发服记录

本次运行注册了 185 个物品、82 个方块、5 种实体和 199 条本模组命名空间内的配方。调整了储箱板、遥测外壳和校准导轨的电路，重跑时没有本模组的 GT 配方冲突警告。

<details>
<summary>服务端探针关键输出</summary>

```text
ASTRA_RECOVERED P01 CHEMICAL transfers=2
ASTRA_RECOVERED L10 CHEMICAL transfers=2
ASTRA_RECOVERED L10 THAUMIC_EV_V1 transfers=2
ASTRA_RECOVERED L10 STARLIGHT_EV_V1 transfers=2
ASTRA_RECOVERED L10 THAUMIC_IV_V1 transfers=2
ASTRA_RECOVERED L10 STARLIGHT_IV_V1 transfers=2
ASTRA_RECOVERED C20 CHEMICAL transfers=2
ASTRA_STATION_FORMED s0_station_kit
ASTRA_STATION_FORMED station_hv_workshop
ASTRA_STATION_FORMED station_ev_workshop
ASTRA_STATION_FORMED station_iv_orbital_assembly
ASTRA_STATION_FORMED station_iv_gravity_chamber
ASTRA_STATION_FORMED station_iv_orbital_smeltery
ASTRA_STATION_FORMED upper_deck_kit
ASTRA_STATION_FORMED station_luv_vacuum_chamber
ASTRA_STATION_FORMED station_luv_orbital_materials
ASTRA_STATION_FORMED station_luv_gravity_control
ASTRA_STATION_FORMED lower_deck_kit
ASTRA_STATION_FORMED station_zpm_cleanroom
ASTRA_STATION_FORMED station_zpm_precision_assembly
ASTRA_STATION_ANNEX_OK
ASTRA_STATION_AIRLOCK_OK
ASTRA_SUN 1.0
ASTRA_ORBIT_OK moon
ASTRA_ORBIT_OK earth
ASTRA_STATION_FULL_OK
ASTRA_DOCK_OK
ASTRA_RECOVERED C20 CHEMICAL transfers=2
ASTRA_PROBE_PASS
```

</details>

## 验证方式

- Forge 节点委托原 MDK。飞行 176,757 项、天体 2,076 项、进度 157 项、电梯碰撞 4 种场景通过。
- NeoForge 节点运行七条飞行回归、2,076 项天体检查以及 9,341 步重型飞行。开发服使用锁定的 GCYR、GTCEu、TC4R、星辉、官方植物魔法、KubeJS 和 Pollution 等依赖。
- [FlightProbe](../../../multiversion/probe/FlightProbe.java) 用无网络对端的 ServerPlayer，在新世界加速 8 次任务与 16 次维度交接。调轨测试通过实际流体能力、指令和耗材启动，同时直接调用每秒推进方法缩短等待。飞往月球途中和月轨均须拒绝 C-20 返航。
- [注册表复核](../../../multiversion/probe/audit.py) 对照 MDK 的物品模型与方块状态，仅排除示例资源。158 个物品和 75 个方块状态均有映射，其中 10 个模块对应带 `_controller` 后缀的控制器，原名用于套件。此对照无法证明所有交互、动态注册或配方的等价性。
- 客户端截图来自测试界面，使用实际物品渲染器和模拟控制台数据。未连接远程玩家，也未加载光影包。

![物品及地面控制中心](rocket-modules.png)

## 仍需区别的范围

本次没有合入 `feature/lunar-ruins-martian-civilization` 独有的文明、原住民、金星、边境和独立 Bandfolk 工程。旧 Forge 的 Oculus 管线补丁、移动网格碰撞和无缝跨维度数据包处理没有逐项复刻。Iris 的可选 uniform 和 sampler 挂钩仍需实机光影验证。现有存档应保留在原 Forge 环境。

专服日志仍可见依赖侧的客户端类扫描、LowDragLib 注解扫描报错。测试环境能启动和完成任务，尚未验证这些报错对其他配置的影响。
