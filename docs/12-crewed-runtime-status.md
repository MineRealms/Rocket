# 载人火箭开发状态与 TODO

更新：2026-12-07。本次是开发快照，尚未达到交付试玩的质量。当前载人版本以本文为准，旧 P0/P1 文档保留历史验收含义。

## 已接入

- 128 方块级曲面三级火箭、独立发射架、指令舱内部、实时仪表和 R 面板。
- 5+5+1 主发动机流程、关机滑行、级间分离、四瓣 SLA 展开抛离、CSM 分离。
- RCS、舱内活动、座椅约束、逆行制动、服务舱分离、简化再入和降落伞。
- Y8000 跨维度；`rocketSpaceFlight` 控制火箭入口，`debugElytraSpaceFlight` 保留鞘翅调试。
- IP 玩家与直接乘坐火箭转移，保持 UUID、任务 ID、燃料、运动和舱内位置。
- Orekit 12.2.1 与 Hipparchus 已打包进发行 jar。上升仍是压缩高度的程序制导，Orekit 处理轨道滑行与 SPS 有限时长点火；再入不是完整气动仿真。
- RocketFlow_ROCKET 光影按新高度映射，保持近地轨道视觉，不启用同步轨道。

## 验证结果

| 项目 | 结果及边界 |
| --- | --- |
| 构建 | 最后一次 `gradlew.bat build --offline` 成功，包含 BakedQuad 缓存；工程没有 Java 单元测试集。 |
| 客户端 | Forge 47.4.29、IP 3.0.7、Oculus 1.8.0、Embeddium 0.3.31、RocketFlow_ROCKET 能进入独立存档。首次 Mixin 包范围错误导致的启动崩溃已修复。 |
| 自然任务 | 已观察发射、分级后 Space、ORBIT、SPS_SETTLE、DEORBIT、SM 分离后 REENTRY、返回 Overworld、CHUTES、LANDED。采样间隔较长，不能视为每阶段视觉验收通过。 |
| 跨维度 | 玩家与火箭维度一致，实体 UUID、任务 ID、乘坐关系和燃料继续保留；采样最终 IDLE、租约 0。专服、重连与压力测试未完成。 |
| 制动 | 实测 SPS 累计约 120 m/s，近地点降到地表以下，随后进入返回流程。 |
| 偏红 | 顶点 overlay 从 0 改成 `OverlayTexture.NO_OVERLAY`；整箭、CSM 截图已恢复正常颜色。 |
| 相机 | 已能显示并跟随整箭；滚轮上限 4096，F5 使用按剩余部件设置的中心。最大缩放、遮挡及全部姿态尚未验收。 |
| 插值 | 已统一箭体、相机、姿态和舱内位置插值，阶段时间改为连续。该版本已运行，但剧烈 Y 抖动的逐帧与低帧率回归未完成。 |
| 控制 | 序号移到连接级限流状态，客户端跨界保持计数；增加 IP 载人路径 Ready 校验。已编译并运行，异常输入与重连需专项验证。 |
| 性能 | 整箭约 3～5 FPS，CSM 曾采样约 19 FPS。服务器平均 tick 多次约 20～30 ms，另有约 44 ms 采样。JFR 1165 个渲染线程样本中，612 个前三级栈含 `SpacecraftMesh.mesh`，大量时间在 Iris 顶点扩展和切线计算；不能把全部抖动归因于 TPS。 |

截图：[整箭与发射架](validation/crewed-20261207/whole-rocket.png)、[Space CSM 返程开始](validation/crewed-20261207/csm-return.png)、[尚未修复的返回舱缺口](validation/crewed-20261207/capsule-gaps.png)。

## 下一步 TODO

按优先级继续；以下都没有完成验收：

1. **返回舱密封。** 窗框和舱门附近确有缺口，玻璃不完整，舱壳裁切过大。补齐压力舱壳、曲面过渡、玻璃及关闭状态舱门，检查全角度接缝与共面重叠；保留舱内空间和舱门动画。
2. **整箭性能。** 最新代码已缓存不透明 BakedQuad、采用批量顶点提交、移除逐部件正则，但只构建通过，尚未安装到当前测试客户端。先在相同场景对比 FPS/JFR；不足时再做部件 LOD 或可靠的 GPU 静态几何缓存。
3. **发动机尾焰。** 噪声 shader、发动机和 RCS 硬点已接入，但 Oculus 截图中喷流不明显或不可见，尚未修好。检查绘制管线、深度、透明混合和亮度，必要时增加兼容材质路径；验证 5+5+1、SPS、RCS，分离期间不得穿过下一级喷火。
4. **黑色闪烁。** 偏红已修，黑色覆盖和闪烁仍需复现。检查壳体重叠、玻璃深度、光影自阴影和近远裁剪，做 Oculus 开关对照。
5. **相机与抖动。** 验证舱内稳定、滚轮不切快捷栏、4096 远景、F5、遮挡、分级中心变化、漂浮和大角度 RCS。记录帧时间、服务器 tick、相机相对舱体误差。
6. **返回姿态。** 新代码为轨道俯仰约 +90°、逆行点火转到 -90°、SM 分离后隔热盾朝向下降。尚缺完整连续外部截图证明。
7. **仪表数据。** 再入、开伞、落地时高度和速度仍可能保留轨道传播值，落地后 MET 继续增加；统一任务和显示数据，避免地面仍显示数百公里及轨道速度。
8. **出舱与重连。** 验证 Shift 拒绝、G 满 3 秒、提前释放重置、危险阶段拒绝、门外支撑和净空，以及跨界/重登后的控制。当前只有单驾驶员与舱内活动，没有真正 EVA。
9. **重复发射场。** `/rocket site` 可重复创建重叠发射架和箭体；`/rocket board` 可能选中较近的旧返回舱。增加明确目标和防重复逻辑，保持测试可重复。
10. **完整回归。** 修完后逐阶段截图：点火、一级/二级关机分离、下一级点火、SLA、CSM、跨界、RCS、SPS、SM、隔热盾、开伞、着陆、出舱；再补多轮往返、异常包、资源重载和专服。

## 开发入口

模型：`art/spacecraft/asterion_spacecraft.blend`；生成器：`tools/build_spacecraft_assets.py`。Blender 窗口曾有未保存修改，重生成前应检查并保留用户修改。

```powershell
# Forge 工程目录
.\gradlew.bat build --offline

# 仓库根目录：装入最新 jar，启动可见客户端
python tools/launch_production_client.py --stage-mods --oculus --validation-bridge --world ROCKET-Crewed-Test
python tools/spacecraft_probe.py state
python tools/spacecraft_probe.py none --camera assembly --capture whole-rocket
```

调试桥为本机 48792，认证从本地 token 文件读取。独立存档、日志和启动记录在 `.local-cache/production/client/`；性能记录在 `.local-cache/validation/rocket-frame-profile.jfr`。这些与 token 均不提交。当前运行客户端不一定对应最新构建，应核对 `production-launch.json` 的安装记录。

操作：`/rocket site`、`/rocket board`、`/rocket launch`、`/rocket return`；R 面板、Z/X 滚转、滚轮远近。G 长按 3 秒仅在 PAD/LANDED、解除约束、靠近舱门且外部安全时出舱；Shift 禁止直接脱离。

任务设计见 [10](10-crewed-orbital-mission.md)，资产规格见 [11](11-spacecraft-asset-spec.md)，历史验收见 [05](05-p0-p1-acceptance.md)。
