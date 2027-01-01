# 隔离冒烟服与并行 GameTest

在一次性目录中启动专服，执行命令，核对保存、退出和错误日志。目录必须为空，或带有工具自己创建的 `smoke-test-only` 标记，避免误写正式存档。首次运行用 `--eula` 指定已接受的 `eula.txt`。

```powershell
py tools/server_fixtures/smoke/run.py forge --game .local-cache/smoke/forge --eula EULA.txt --script checks.txt
py tools/server_fixtures/smoke/run.py neo --game .local-cache/smoke/neo --eula EULA.txt --script checks.txt
py tools/server_fixtures/smoke/gametest.py --project :astra-civilization --namespace bandfolk --game .local-cache/smoke/gametest
```

- 脚本每行一条命令，`命令 => 正则` 检查回复，`sleep 秒` 等待，`restart` 保存、停服并重新载入同一世界。
- NeoForge 由 GCYR 多版本检出承载，用 `--host` 指定。它加载已构建的 JAR，运行前先构建主模组和两个附属。运行期间不要重新构建。
- `--gradle=-Dia.smoke.gametest=bandfolk` 允许在冒烟服里执行 `/test run <名称>`。NeoForge 的名称为下划线形式，可在末尾加次数重复执行。`/test run` 不触发批次收尾。GameTest 失败不影响 `run.py` 的退出码，请查看日志中的 `LogTestReporter`。
- 寻找自然遗迹的测试需要 `--structures` 和新世界。NeoForge 的 GameTest 服务器使用平坦世界预设，普通附加维度 JSON 不会自动成为服务器维度；涉及真实火星、谷神星等维度的用例应在冒烟服里执行。Forge 整包的 GameTest 服务器自带这些维度。
- `gametest.py` 按批次把全套用例分到多台服务器，合并结果并返回退出码。`--only` 按方法名筛选，`--repeat` 让每台服务器都跑全部选中用例，`--times 次数` 让每台服务器连续重复，两者都用来区分偶发失败。默认 4 台，每台堆 3 GB。整包（`--project :`）负载大得多，用 `--shards 2`。区块在后台线程加载，机器过载会使等待远处实体的用例超时，不要同时运行其他重型任务。
- Forge 1.20.1 的测试服按 `server.properties` 建世界，默认是随机种子的正常地形，沙砾会塌进场地。`gametest.py` 每次写入平坦世界和固定种子。
- Forge 1.20.1 的测试服不会等待区块就绪，也不会卸载跑完的用例。`gametest.py` 让每批用例等自己的区块开始运算后再启动，每批从早晨开始，结束后移除全部非玩家实体和附近的容器，并释放强制加载的区块，同批用例最多 16 项。用例需要的场景应自己布置，不能依赖其他批次留下的内容。
- 文明附属单独运行时没有装 GregTech，相关用例会直接通过。改动 GT 工单、试车或工厂逻辑后，要跑整包：`--project : --namespace bandfolk`。
- NeoForge 附属可用 `--loader neo --project :astra-civilization` 独立运行；用 `--mods` 传入当前 IA、GTCEu、KubeJS 和 Rhino JAR 才能覆盖整合行为。使用旧 IA JAR 不会验证当前主模组修改。
- NeoForge 主模组（Stonecutter 节点 `:1.21.1-neoforge`）用 `--loader neo --project :1.21.1-neoforge --namespace immersiveastra` 运行，`gradle_home` 自动切到 `neoforge/`。主模组 `jarJar` 打包的 `orekit`/`hipparchus` 在非打包的 smoke 运行中不在 FML 的 `legacyClassPath.file` 里，`neo-addon.gradle` 会把它们从 `runtimeClasspath` 追加到 `smoke*LegacyClasspath.txt`；`--mods` 仍需传 GTCEu、KubeJS、Rhino JAR。
- NeoForge 的 `--test-moon` 只在隔离世界中创建平坦 `gcyr:luna`，同时为 GameTest 提供包含该维度的平坦预设。若传入模组已提供月球维度则拒绝覆盖；此模式验证身份、工单和生命保障，不证明 GCYR 自然生成正确。
- `--skip-batches-from` 接受前轮控制台日志，只跳过有 `SMOKE CLEAR` 完成标记的批次。被跳过批次的失败必须单独复测；用例数以 `GAME TESTS COMPLETE` 为准，进程未正常结束会让汇总失败。
- 测试服直接读取 `build/classes`。服务器运行期间不要重新编译同一项目。几组测试并行时，等前一组的 `build.log` 出现 `BUILD SUCCESSFUL` 再启动下一组。
- 整包每台约占 4 GB 内存，附属约 1.5–2 GB。Gradle 把依赖解析文件写在 `~/.gradle/.tmp`，不受 `TEMP` 影响，同时启动多台时需要 350 MB 以上，用户目录所在磁盘写满会使启动失败。
