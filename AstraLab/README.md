# AstraLab · 沉浸式火箭玩法调试台

在浏览器里单独测试发射、登月、货运和行星探索。选择一个步骤即可载入它的标准起点，修改参数后可以单步执行，或直接运行到结束或受阻。

![S-0 空间站](assets/gallery/05-station-cylindrical-master-view.png)

## 打开网站

在包含调试台的分支点 **Code → Download ZIP**，解压后双击 **AstraLab/index.html**。也可以单独复制整个 AstraLab 文件夹。使用网站无需安装 Minecraft、Java 或 Node.js。

[完整玩法和故障目录](关键玩法与调试目录.md) 收录 7 组共 90 个独立实验、303 个故障预设和 768 个物品索引条目。可以先试下面三项。

| 系统 | 复现方法 |
| --- | --- |
| 自定义舱段与机械臂 | 选「刚好停电」，点击「补足施工电量」，继续装配。 |
| 母站变轨与登月 | 直接点「取样并回站」，从月面开始返航。 |
| 遥测工作流与热控板 | 选「缺一块铜板」，将轨道铜板从 3 改为 4，确认地面收到 4 块热控板。 |

网页把现场、运行记录和快照保存在当前浏览器中。换浏览器、移动目录或更新下载包前，请先在「我的快照」导出备份。工作流 JSON 和调试快照使用不同的格式。

## 数据来源与验证范围

玩法基线为 [MineRealms/Rocket 的 a27f859b 版本](https://github.com/MineRealms/Rocket/tree/a27f859b64fab59aaee0e8aa9632cada97f1bb84)，以 Forge 1.20.1 为主。首页游戏截图、接驳模型展示图与物品贴图来自该版本的 docs 和资源目录。各实验的「规则依据」链接到对应提交，查看这些链接时需要联网。

飞行计算器的 8 组标准轨迹由原项目的 HvFlightComputer 按 0.05 秒步长生成。物品索引由共享 ItemCatalog 与中文语言文件合并，包含双版本差异和选装项目。工作流静态检查使用 52 种节点的端口定义。

其他系统按代码与文档推演关键条件和消耗，具体简化范围见各调试页。网页自检只验证规则模型，无法检验真实存档、跨维度加载、联网或图形渲染。

## 开发与维护

在 AstraLab 目录运行以下命令。前两项只依赖 Node.js，第三项需要 Playwright 和 Edge。浏览器截图输出到 build/lab-qa。

~~~sh
node tools/check.cjs
node tools/guide.cjs
node tools/browser.cjs
~~~

修改规则时请保持已有系统编号、字段和预设顺序稳定，新增系统按[模块接口](tools/CONTRACT.md)接入 index.html。

重建物品、节点与轨迹数据时，脚本默认从 AstraLab 的上级目录读取 Rocket 源码。若单独复制了调试台，请将环境变量 ROCKET_SOURCE 指向本地 Rocket 检出目录。将 ASTRA_LAB_JDK 指向 JDK 17，另需 Git、Python 3 和 Gradle 缓存中的 Hipparchus 3.1。设置 ROCKET_SOURCE 后，规则测试也会核查源文件路径。

~~~sh
python -X utf8 tools/database.py
python -X utf8 tools/flight.py
node tools/guide.cjs
node tools/check.cjs
~~~
