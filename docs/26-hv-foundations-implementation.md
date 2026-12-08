# HV 基础与天体服务实施记录

日期：2026-12-08。对应 [24 号内容计划](24-space-program-and-industry.md) 的 D1 首批基础，以及 [25 号天体计划](25-celestial-simulation-and-rendering.md) 的 C0a/C0b。本批不包含新火箭的生存首航、客户端天象或空间站。

后续更新：HV 制造、机器、P-01/L-10 飞行与回收现已接入，操作及新验证见 [27 号首航记录](27-hv-first-flight.md)。下文保留首批基础交付时的范围，不再用其中“尚未接入”描述当前状态。

## 1. 已交付

### 电压目录

`core/progression/ProgressionCatalog` 定义六个运输家族，P-01 与 L-10 均为 HV 起步；LV 没有航天内容，MV 仅允许通用材料阶段。EV 载人、IV 重型、LuV 超重型和 UV 高能系统仍按 24 号计划推进。

这是服务端可查询的电压元数据，不是制造、科研或任务授权实现。当前没有注册这些新机器/配方，不能凭目录查询获得免费载具或建站权限。诊断入口为 `/astra progression HV` 等档位查询。

普通目录代码通过 OpenCode `opencode/hy4-flash-free` 编写，审核后修正了原型箭操作分类；核心天体计算由主代理实现。

### P-01 / LP-0 模型

| 文件/部件 | 已完成内容 |
| --- | --- |
| `art/spacecraft/proto/p01_proto.blend` | HV 小型无人原型箭、仪器返回舱、LP-0 发射台 |
| `assets/immersiveastra/spacecraft/proto/` | OBJ/MTL、材质、分件和 manifest |
| 火箭 / 回收伞 / 发射台 | 分别 1056 / 188 / 612 三角面 |
| 几何检查 | 分件闭合边与正体积检查通过；级体和分离端面有封盖 |
| 接口 | 分离枢轴、喷口、脐带缩回和碰撞策略记入 manifest |

预览为同目录的 `assembly.png`、`pad_detail.png`、`separation.png`。`tools/build_p01_assets.py` 可重建资产。

已在用户打开的 Blender 中建立 `Immersive Astra - P01 HV review` 新场景：从左至右为总装、分离/回收、独立 LP-0。原有未保存场景保留，未覆盖源工程；`tools/show_p01_in_blender.py` 是排列脚本。当前只完成本批 P-01/LP-0，L-10 等新型号尚未建模；既有 S-50 不属于本批新模型。

运行时 Assimp 显示、碰撞拟合、点火、分离和探空回收尚未接入。导出完成不代表已可发射。

### 离线天体与时钟

- `core/celestial/CelestialEngine` 使用已依赖的 Orekit 12.2.1，独立数据上下文和 DE430；地球/月球分别求位置，采用各自 GM 和 IAU 旋转。
- 版本化 `bodies.json` 显式绑定地球、月球、火星、金星、水星、比邻星 b。比邻星系统的假设参数始终带 `estimated` 标记；黑洞和未知天体没有地球兜底。
- `UniverseClockSavedData` 在主世界保存独立时钟 UUID、revision、tick/TT 秒偏移、暂停状态与定义 hash。按服务器 tick 以 1× 推进，停服不走时，不追墙钟；不读取维度 `dayTime`。
- `ObserverFrame` 统一 SI 坐标与局部 east/up/south 坐标，输出太阳方向、距离、角半径、辐照度和遮挡比例；`SolarPower` 提供面积、效率、朝向和遮挡的纯功率查询。
- `CelestialService` 对绑定维度做约 1 Hz 诊断采样：轨道绑定使用 400 km 参考圆轨道，地表绑定使用经纬度 0/0、高度 1 m 的参考观察者。这不是实际玩家、飞船或站点的轨迹；没有修改既有任务动力学参数。
- 缺数据、hash 不符或 epoch 越界有诊断并停止采样；不静默使用旧结果或切到地球常量。没有每帧 GL/客户端依赖。

数据来源与精度限制见 [第三方数据记录](third-party-celestial-data.md)。本批没有导入 GTOCore/GTNN/GTCA 源码或材质，也没有增加它们的运行依赖。

## 2. 验证结果

### 构建与断言

使用 Java 17，在 MDK 目录执行：

```powershell
.\gradlew.bat build --offline --no-configuration-cache
```

构建通过，`check` 已依赖以下 Java 断言任务，不是只有编译成功：

| 验证 | 结果与范围 |
| --- | --- |
| `verifyCelestial` | 243 项通过：六天体、距离/方向/角尺度、日照与日食、参数/日期边界、星历 hash、时钟保存恢复 |
| `verifyProgression` | 149 项通过：LV/MV/HV、六家族和档位能力 |
| `tools/check_optional_boundaries.py` | 24 个受检 Java 文件，0 违规 |
| `git diff --check` | 通过 |

### 含 GCYR 的专服冒烟

脚本：`tools/validate_gcyr_foundations_server.py`。独立 profile 为 `.local-cache/gcyr-foundations-server`，不使用玩家存档；包含 GTM 7.5.3、GCYR 快照 `2c5f875`、LDLib、Registrate、Configuration、ModularUI、Rosetta 与本 Mod。脚本由 OpenCode 编写，审核并修正后实际执行。

最终报告：`.local-cache/validation/gcyr-foundations-20261208-183427.json`，**99/99 项通过**，两次启动均正常停止。

| 场景 | 实际结果 |
| --- | --- |
| GCYR 适配 | `provider=gcyr`，14 绑定 / 13 唯一维度；服务端 launch/scanner Mixin 生效，无失败 |
| 六天体查询 | 均可计算，恒星角尺度/辐照随距离不同，比邻星估算标记保留 |
| 原版时间隔离 | 暂停宇宙时钟后，在 `gcyr:overworld_orbit` 执行 `time set night`，地球观测数值完全一致 |
| 保存重启 | 宇宙时钟 UUID、暂停状态、TT 秒 `12345.125` 完整保留 |
| 错误输入 | 有效期外日期与未支持黑洞被拒绝，不改成地球查询 |
| 电压目录 | LV 无航天、MV 仅基础材料、HV 列出 P-01/L-10 |

首轮启动约 55.8 秒，重启约 57.5 秒；不是游戏帧耗时或运行期 tick 性能结果。该 fixture 不带客户端，因此服务端 sky Mixin 状态为 `null` 是预期。

专服 fixture 加载 AssimpLoader 时曾在模块引导阶段报 `Module org.lwjgl not found, required by org.lwjgl.assimp`，本次逻辑验证因此排除了该可选 Mod。没有改动玩家客户端的 Mod 文件；本报告不能作为 Assimp 专服或碰撞验收。早期启动/命令解析问题均修复后重新跑完两次启动；以上只引用最终通过报告。

这次没有重跑既有完整载人发射/返回任务；其历史验证保留在 [23 号记录](23-d0-provider-implementation.md)。新天体计算也尚未接入客户端，不能据专服结果宣称已修正所有天空和阴影。

## 3. 诊断入口

以下命令需权限等级 2。时间单位为自 J2000 TT 起的 SI 秒；更改只影响新宇宙时钟。

```text
/astra celestial status
/astra celestial observe immersiveastra:earth
/astra celestial surface immersiveastra:earth 0 0
/astra celestial pause true
/astra celestial time 12345.125
/astra celestial pause false
/astra progression HV
```

`observe` 使用诊断参考轨道，`surface` 接收纬度和经度。重新运行专服脚本会新建隔离小存档并保存日志/报告，不会续跑用户试玩世界。

## 4. 下一批按此顺序

1. C0c：把实际飞船/站点的物理观察者接入天体服务，定义网络快照、版本/ACK、客户端插值；旧任务安全完成前保留其参数版本。
2. C1：原版和 RocketFlow/Oculus 同步消费太阳方向、角尺度、辐照与遮挡。先做地球/月球升降和日照/夜侧，再逐个验收其余轨道；太阳、主光源、阴影使用同一变换，补截图和 GPU 采样。
3. V0/V1：注册 P-01/LP-0，实际燃料/能源/质量账本、点火与回收、遥测凭证、HV 制造/研究链；专服先跑资源与保存，再做客户端首航。LV/MV 无航天配方必须由注册结果验证。
4. 模型下一件为 L-10/LP-1，接着 C-20 与对接圈、S 站/OP-1；不把未建工程标为完成。
5. 后续接 GTNN/GTCA 可选材料/配方 overlay、GTO 内容吸收及实物方块站。每项都需独立闭环，不将本文基础完成当成联动完成。
