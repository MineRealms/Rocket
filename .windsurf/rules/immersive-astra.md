---
trigger: always_on
---

# Immersive Astra · Windsurf

开始任务前读取仓库根目录的 [AGENTS.md](../../AGENTS.md)，按其中的任务分工、开发环境和验收要求执行。若当前工具没有自动加载，请主动打开全文，并将适用要求传给子代理。

- 优先 GPT 6.3 Astra。渲染代码和图形绘制仅交给 Astra XHIGH 或以上。新材质默认 32×32，未经用户明确授权禁止使用扩散生图模型。
- 允许委派时按任务选 SOL、TERRA 等。外部 Agent 优先旗舰模型。GLM、DeepSeek、MiMo、HY4 等仅作检索和轻量浏览分析子任务。缺少指定能力时如实说明。
- 先查 SKYDIVE。实时调试用 MineRealms/RosettaRemoteDebugBridge 的 Java 脚本，无法完成的操作用 Computer Use。
- 每项任务完成后运行 headless 服务器冒烟测试并向用户汇报。客户端相关改动必须启动游戏验证，交付截图或 MineRealms/Director 短视频。
- 改共享 NPC 行为改 `forge/gradle/shared/*.java.template` 并登记生成脚本白名单，不改 `build/generated`；NeoForge 主模组 Stonecutter 任务写 `:1.21.1-neoforge`（构建目录在 `neoforge/versions/<节点>/build`）；测试服运行期间禁止编译同一项目。
- 读 UTF-8 中文用 `Get-Content -Encoding UTF8`；PowerShell 调 Gradle 的 `-D` 参数用单引号包成整体；跑测试前确认 C 盘（`~/.gradle/.tmp`）有足够临时空间，主模组测试所需 GTCEu/KubeJS/Rhino JAR 通过 `--mods` 传入。
