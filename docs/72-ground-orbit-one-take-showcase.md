# ARCANA Homeport 1：地面到轨道展示验收

## 结论

本轮完成了一个隔离展示副本的地面到轨道实机录制，并修复 Director 实况录制在客户端维度切换时丢失录制序列的问题。主片是完整的 1080p MP4，画面从地面发射区进入轨道世界，随后展示 Homeport 1 空间站和地球背景。

空间站内部也已在同一展示副本中完成实机取景，作为独立的 1080p 验收素材保存。当前主片的连续录制在轨道站外景结束，内部画面没有被伪装成主片内的一镜到底片段。

## 交付物

| 内容 | 文件 |
| --- | --- |
| 地面到轨道主片 | `.local-cache/director-orbit-20261226/client/director/movies/live-20261226-180504-080/video.mp4` |
| 主片序列元数据 | 同目录 `sequence.txt`、`timestamps-us.txt`、`complete` |
| 轨道站外景关键帧 | `.local-cache/director-orbit-20261226/client/screenshots/final-170-recheck.png`、`showcase-orbit-docked.png` |
| 空间站内部关键帧 | `.local-cache/director-orbit-20261226/client/screenshots/showcase-station-interior.png` |
| 空间站内部实况片段 | `.local-cache/director-orbit-20261226/final/station-interior-live-1080p.mp4` |
| 地面发射区关键帧 | `.local-cache/director-orbit-20261226/client/screenshots/showcase-c20-pad.png` |

`.local-cache` 被仓库忽略，交付物保留在本机展示副本中，不会进入模组源代码提交。

## 主片验收

主片由 Director `/director live` 生成，ffprobe 复核结果如下：

| 项目 | 值 |
| --- | --- |
| 编码 | H.264 |
| 分辨率 | 1920x1080 |
| 帧数 | 14,252 |
| 时长 | 562.535827 秒 |
| 录制目录 | `live-20261226-180504-080` |
| 完成标记 | `complete` 存在 |

170 秒关键帧同时出现 Homeport 1、地球和 Director 的“已切换场景世界 `gcyr:overworld_orbit`”提示，证明主片确实跨过了客户端维度切换，而不是只在地面世界中模拟天空背景。

## 火箭和对接验收

验证使用隔离副本 `Immersive-Astra-Director-Orbit-2026-12-26`，没有修改原始存档 `IV-Launchworks-Arcana-Orbit`。

- C20 使用 LP2 发射台工作流启动，发射前资源齐全。
- 日志记录了 `ASTRA_TRANSIT_BEGIN/END` 和 `ASTRA_HV_PHASE ... ORBIT`。
- 真实运行状态曾确认：维度为 `gcyr:overworld_orbit`、阶段为 `ORBIT`、`docked=true`，并保留 Homeport 1 的站点 UUID `98355343-2a06-4de1-b39b-7418ca31dea0`。
- 轨道站锚点为 `BlockPos{x=36864,y=128,z=36864}`，主站名为 `Homeport 1`。

对接状态来自单独的服务端状态检查和轨道站截图；主片本身可确认到达轨道和展示空间站外景，但没有把这次单独的状态检查误写成片内可见的对接特写。

## Director 修复

已在 Director 仓库提交并推送以下改动：

- `Studio` 在 `/director live` 录制期间把渲染世界交接到新的客户端维度，保留同一个 `FrameSequence`。
- `EntityTracking` 在实体自然重建后按 UUID 查找并重新绑定新的数字实体 ID。
- `LIVE.md` 和 `CLOCK.md` 补充跨维度实况录制约束和使用方式。

Director Forge 检查通过，包含 LiveClock、Tracking 和其它回归程序；`git diff --check` 也通过。静态 JSON 镜头仍然保持单客户端世界约束，跨维度的一镜到底应使用 `/director live`。

## 已知边界

主片已完成地面到轨道站外景的连续实况录制。空间站内部取景已经在实际存档中验证，并额外录制了 19.616667 秒的 Director 实况片段。它是独立的内部片段，不冒充主片内的一镜到底；若要发布严格意义上的“外景连续进入内部”成片，需要把外景和舱门穿越放在同一次客户端实况录制中重新验收。
