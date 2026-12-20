# 方形火箭实机测试

日期：2026-12-07。用户要求恢复游戏测试后，在独立存档 `ROCKET-Crewed-Test` 运行。使用真正可见的 Windows 客户端，非 headless。

## 环境与版本

- Forge 1.20.1 / 47.4.29，Java 17.0.18。
- Immersive Portals 3.0.7、Oculus 1.8.0、Embeddium 0.3.31，光影 `RocketFlow_ROCKET`。
- 1280×720，渲染/模拟距离 12，帧率上限 60，失去焦点时不暂停。
- 自然飞行 jar SHA1：`646dd17f20ce0391be3baea5cd81cd2308aa5152`。当时模型全部部件共 5778 三角面。
- 降落伞、窗洞封边和相机取景修复后的复查 jar SHA1：`ce04d15b5301938d21c4d6de747954059937b10e`。模型全部部件共 6010 三角面。
- 最终安装 jar SHA1：`aba5d3703df82d71f77760701161ede026efdf5f`，包含登乘提示和面板数值格式修复；安装记录位于本地 `production-launch.json`。

## 自然任务

新建不重叠的发射场并登乘，正常启动倒计时。没有强制跳阶段、改阶段计时或传送飞船。初段手动采样确认 ASCENT2 和一级分离碎片；连续记录从 COAST 开始。安全入轨后发出一次正常返航命令，其余过程由任务状态机推进。

| 连续记录阶段 | 维度 | 样本 | FPS 范围 | 最高服务器平均 tick，ms |
| --- | --- | ---: | ---: | ---: |
| COAST | Overworld | 1 | 52 | 45.36 |
| COAST | Space | 12 | 38–60 | 43.35 |
| ORBIT | Space | 6 | 53–60 | 32.54 |
| SPS_SETTLE | Space | 1 | 44 | 18.30 |
| DEORBIT | Space | 17 | 53–56 | 39.60 |
| SM_SEPARATION | Space | 2 | 51–55 | 36.46 |
| REENTRY | Space | 11 | 49–56 | 37.88 |
| REENTRY | Overworld | 85 | 50–60 | 52.07 |
| CHUTES | Overworld | 83 | 48–60 | 45.26 |
| LANDED | Overworld | 1 | 57 | 25.58 |

连续记录约 621 秒、219 个样本，FPS 样本中位数为 55。这不是帧时间分布或对照基准测试，不能将 60 FPS 上限当作实际性能极限。服务器列为游戏 API 返回的平均 tick 时间采样最大值，不能当成单 tick 峰值。整箭待发射另有 60 FPS 采样。

任务标识：

- 根实体：`5d9cced2-a1c2-4b48-87ce-f7c0fd4d1a80`。
- FlightId：`d653abd0-ccfd-4eee-9a64-9138036200c3`。
- Space 与 Overworld 记录保持相同标识，玩家持续乘坐同一根实体。
- 最终主世界位置约 `(408, 76.1, 128.062)`，雷达净空 `0.1`，实体速度 `0`，传送租约 `0`。
- 返回遥测为 RETURN/SURFACE，失效导航速度及近远地点不再用于返回仪表。主伞下降速度约 `3.6 m/s`。

## 发现并修复

1. 原伞衣只有朝上的表面，从下方看不到；新增分开的内衬并封闭伞缘。
2. 原绳索只覆盖伞下六格，未接到舱顶；改为每伞四根连续三棱柱绳。
3. 开伞后相机仍围绕舱体中心；按减速伞/主伞设置中心与默认距离，兼顾舱体和伞衣。
4. 窗洞网格内部重复封边和发动机甲板侧面共面；删除内部重复面，甲板内缩 0.02 格。
5. 原版登乘提示仍写着 Shift 下车；登乘时替换为座椅约束状态，并在下船后清除相机的任务关联。
6. 测试脚本在旧发射台尚未加载时误判空地，重复生成塔架。改成先传送、等待区块和实体加载、再核对占用或复用待发射火箭。移除了本次测试在 X408 重复生成的一座塔架；随后重新 setup 保留同一待发射根实体，并确认该位置只剩一个塔架。旧存档 X152 的历史重复塔架未清理。
7. R 面板将翻译加载器规范化后的 `%s` 当作原始浮点格式使用，导致电量与氧气显示大量小数。数值改为先按指定精度和符号格式化，再作为翻译参数传入；非有限值显示 `--`。

原生 Windows 窗口滚轮检查：相机距离从 180 变成 439.453125 格，仍挂载在同一火箭；完成后恢复 180 格。4096 上限和所有遮挡姿态仍待检查。

修复后的开伞复查明确使用 `test:chutes` 调试入口，随后正常下降至着陆。这只验证开伞模型、取景及着陆流程，不能算第二次完整自然往返。

## 出舱检查

在安全发射台上，通过调试桥设置客户端真实 `EXIT` 键状态，由正常客户端 tick 发送控制包；没有直接调用服务端出舱方法或修改确认计时。靠近舱门使用测试夹具定位，因此不代表已验收键盘走到舱门的全程。

| 检查 | 结果 |
| --- | --- |
| 原版 Shift 脱离请求 | 被阻止，仍然乘坐 |
| 坐在座椅上长按 G | 被阻止，计时为 0 |
| 解除约束并到安全舱门 | `ExitStatus=ready` |
| 短按 G | 计时增长但仍然乘坐 |
| 提前松开 | 计时归零 |
| 连续确认达到 60 个服务端 tick | 正常离开，客户端乘坐关系同步解除 |

## 截图

- [整箭与发射架](../validation/square-20261207/pad.png)。这是清除本次测试重复塔架后的截图；远景仍有碎纹和云层颗粒，光影外观尚未全部验收。
- [ASCENT2 五机尾焰](../validation/square-20261207/ascent2-engines.png)。原始自动命名含 first-stage，实际采样阶段是 ASCENT2。
- [Space 入轨](../validation/square-20261207/orbit.png)。这是窗洞封边修复前的画面，仍可见黑色碎纹。
- [返回主世界](../validation/square-20261207/reentry.png)。
- [自然任务着陆](../validation/square-20261207/landed.png)。
- [方形舱内与实时仪表](../validation/square-20261207/cabin.png)。
- [修复后的减速伞](../validation/square-20261207/drogue-fixed.png)。
- [修复后的主伞](../validation/square-20261207/main-fixed.png)。
- [最终待发射面板](../validation/square-20261207/ready-panel.png)。

## 复现与余项

```powershell
python tools/launch_production_client.py --stage-mods --oculus --validation-bridge --world ROCKET-Crewed-Test
python tools/spacecraft_probe.py setup --camera assembly
python tools/spacecraft_probe.py launch
python tools/crewed_runtime_watch.py --seconds 1800 --return-after-orbit 12

# 仅对独立安全发射台执行，会操作当前玩家与舱门位置
python tools/crewed_egress_suite.py
```

连续原始记录与出舱结果在本地 `.local-cache/validation/square-flight.json`、`square-egress.json`。调试桥 token 不提交。

仍需完成：一级/二级/三级每次分离与点火的连续视觉验收、SLA 与 RCS 特写、光影自阴影和黑色碎纹专项、逐帧相机误差、资源重载、危险地形/水面/体型变化出舱、重连及专服测试。下降仍为简化程序，未实现完整气动再入和水面浮力。
