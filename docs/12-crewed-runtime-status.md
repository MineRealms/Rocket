# 载人火箭开发状态与 TODO

更新：2026-12-07。本次是开发快照，尚未达到交付试玩的质量。当前载人版本以本文为准，旧 P0/P1 文档保留历史验收含义。

## 本轮 BUG 修复

用户已要求停止游戏内测试，当前客户端继续执行先前启动的返回程序。本节列出源码和模型变更；新构建尚未装入客户端，不把编译或模型检查当成游戏验收。

- 返回舱重新按精确窗洞划分曲面，补齐五块玻璃、窗洞内壁、舱肩和舱顶。关闭舱门后的外包络为 1800 个三角面、2700 条焊接边，无开放或非流形边。新 Blender 源文件为 `art/spacecraft/asterion_spacecraft_sealed.blend`，保留旧文件。
- 舱门改用资源里的铰链旋转，向外打开 -105°，替换原来的平移；删去相邻油箱重复端盖、错开内衬与外壳，减少共面闪烁。整箭从 110462 降到 69696 个三角面。
- 不透明模型按部件和纹理合并成静态 GPU 缓冲，只更新变换与光照。光照用逐次绘制的 UV2 常量，避免不同实体之间因光照不同反复重建模型；资源重载在渲染线程释放缓冲。
- Oculus 下尾焰改用受支持的实体自发光材质和原创动画纹理，保留无光影时的 GLSL 路径；增加下级未分离时的点火遮挡联锁，并在实体渲染阶段提交尾焰批次。
- 相机插值改用原版实体渲染所用的 `xOld/yOld/zOld`，位置突变时同步重置两组历史坐标，修复传送后单帧箭体与相机错位的代码路径。
- 发射时归零任务计时，PAD/LANDED 不再累计；地面高度、速度、轨道状态归零，着陆时清除残留导航速度。
- `/rocket site` 拒绝附近已有发射架的重叠创建；`/rocket board` 过滤不可登乘飞船并优先选择待发射火箭。

这次旧客户端的自然发射已到达 `rocketmod:space` 的 ORBIT，根实体与任务 ID 保留、乘坐关系保留、租约归零；用户随后要求返回，已确认进入 DEORBIT。停止测试后未继续读取或干预游戏状态。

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
| 构建 | 本轮模型、尾焰和静态 GPU 批次构建通过；停止游戏测试后仅执行源码编译和 jar 打包。工程没有 Java 单元测试集。 |
| 客户端 | Forge 47.4.29、IP 3.0.7、Oculus 1.8.0、Embeddium 0.3.31、RocketFlow_ROCKET 能进入独立存档。首次 Mixin 包范围错误导致的启动崩溃已修复。 |
| 自然任务 | 已观察发射、分级后 Space、ORBIT、SPS_SETTLE、DEORBIT、SM 分离后 REENTRY、返回 Overworld、CHUTES、LANDED。采样间隔较长，不能视为每阶段视觉验收通过。 |
| 跨维度 | 玩家与火箭维度一致，实体 UUID、任务 ID、乘坐关系和燃料继续保留；采样最终 IDLE、租约 0。专服、重连与压力测试未完成。 |
| 制动 | 实测 SPS 累计约 120 m/s，近地点降到地表以下，随后进入返回流程。 |
| 偏红 | 顶点 overlay 从 0 改成 `OverlayTexture.NO_OVERLAY`；整箭、CSM 截图已恢复正常颜色。 |
| 相机 | 已能显示并跟随整箭；滚轮上限 4096，F5 使用按剩余部件设置的中心。最大缩放、遮挡及全部姿态尚未验收。 |
| 插值 | 已统一箭体、相机、姿态和舱内位置插值，阶段时间改为连续。该版本已运行，但剧烈 Y 抖动的逐帧与低帧率回归未完成。 |
| 控制 | 序号移到连接级限流状态，客户端跨界保持计数；增加 IP 载人路径 Ready 校验。已编译并运行，异常输入与重连需专项验证。 |
| 性能 | 整箭约 3～5 FPS，CSM 曾采样约 19 FPS。服务器平均 tick 多次约 20～30 ms，另有约 44 ms 采样。JFR 1165 个渲染线程样本中，612 个前三级栈含 `SpacecraftMesh.mesh`，大量时间在 Iris 顶点扩展和切线计算；不能把全部抖动归因于 TPS。 |

历史截图：[整箭与发射架](validation/crewed-20261207/whole-rocket.png)、[Space CSM 返程开始](validation/crewed-20261207/csm-return.png)、[本轮修复前的返回舱缺口](validation/crewed-20261207/capsule-gaps.png)。新舱体预览在 `art/spacecraft/capsule_*.png`。

## 下一步 TODO

按优先级继续；以下都没有完成验收：

1. **返回舱密封验收。** 本轮模型修复和闭合边检查已完成；游戏内玻璃、铰链舱门和出舱净空尚未验收。
2. **整箭性能验收。** BakedQuad 版本实测仍约 4 FPS。本轮已改成静态 GPU 几何缓存并减少面数，新版 FPS/JFR、Oculus 阴影及资源重载尚未验证。
3. **发动机尾焰验收。** 本轮已加入 Oculus 实体自发光材质和正确的批次提交；5+5+1、SPS、RCS 及关机分离画面尚未验证。
4. **黑色闪烁。** 已修掉重复端盖及舱体内衬共面重叠；光影自阴影、透明深度和近远裁剪仍需分开确认，不能宣称所有黑色闪烁已解决。
5. **相机与抖动。** 验证舱内稳定、滚轮不切快捷栏、4096 远景、F5、遮挡、分级中心变化、漂浮和大角度 RCS。记录帧时间、服务器 tick、相机相对舱体误差。
6. **返回姿态。** 新代码为轨道俯仰约 +90°、逆行点火转到 -90°、SM 分离后隔热盾朝向下降。尚缺完整连续外部截图证明。
7. **再入仪表数据。** 本轮已修复地面仪表和任务计时。再入、开伞仍使用无大气阻力的轨道传播值，需要把气动下降数据与压缩后的世界路径一致处理，并清楚区分导航数据和雷达高度。
8. **出舱与重连。** 验证 Shift 拒绝、G 满 3 秒、提前释放重置、危险阶段拒绝、门外支撑和净空，以及跨界/重登后的控制。当前只有单驾驶员与舱内活动，没有真正 EVA。
9. **发射场管理。** 重复创建和登乘目标筛选已修；旧存档中已经重叠的发射架不自动删除，后续补明确目标及回收命令。
10. **完整回归。** 修完后逐阶段截图：点火、一级/二级关机分离、下一级点火、SLA、CSM、跨界、RCS、SPS、SM、隔热盾、开伞、着陆、出舱；再补多轮往返、异常包、资源重载和专服。

## 开发入口

模型：`art/spacecraft/asterion_spacecraft_sealed.blend`；生成器：`tools/build_spacecraft_assets.py`。旧源文件保留，Blender 窗口中的用户修改仍应单独保留。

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
