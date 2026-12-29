# IA 指令手册

在聊天栏输入 `/ia`，点指令把它填入输入框，点 **[+]** 展开下一级。按 **Tab** 补全下一项。点击帮助里的指令不会直接执行建站、转让或拆除。

| 想做什么 | 输入 |
| --- | --- |
| 查看当前身份能用的指令 | `/ia` 或 `/ia help` |
| 逐级查找空间站操作 | `/ia help station` → `/ia help station id` |
| 打开站点目录 | `/ia station directory` |
| 给站点改中文名 | 输入 `/ia station `，按 Tab 选站点，再输入 ` rename 广寒 货运港` |
| 查当地灾害与预警 | `/ia expedition weather` |
| 查选址天气和最低透光率 | `/ia environment forecast` |
| 查本人的[厂区负荷、磨损和前哨威胁](industrial-environment.md) | `/ia environment` |
| 向当前威胁本厂的前哨交涉 | 在厂区附近主手持 4 个金锭，执行 `/ia diplomacy truce` |
| 查看船体损伤 | `/ia vessel hull` |
| 查看管理指令 | OP 输入 `/ia op`，再用 `/ia help op celestial` 等逐级查看 |

**普通指令**按玩法权限执行。能看到指令，不代表能替别人开船、改站名或管理航线。**OP 指令**统一在 `/ia op`，要求权限等级至少为 2。部分操作还要求以玩家身份站在现场。服务器控制台输入时去掉开头的斜杠。

下文用 `<参数>` 表示需要填写的值，`[内容]` 可省略，`a|b` 选一项。不要输入括号和竖线。帮助路径用参数名，例如 `id`，实际操作要填 UUID。站点、线路和工作流版本的候选项取决于访问权限与当前选择。旧的独立根指令已移除，命令方块、快捷键宏和外部脚本也要更新。

## 普通指令

| 两版通用 | 操作与权限 |
| --- | --- |
| `/ia yard [status]`、`/ia yard upgrade <舱组> <槽>` | 建造员查看本站工单、按编号升级电池。舱组从 1 开始，槽为 1～4 |
| `/ia yard gt`、`/ia yard order`、`/ia yard stop` | 当前施工员绑定脚下 GT 总线、启用收货总线缺货订购或解除供料。[施工手册](60-procedural-station-construction.md#补料与换件) |
| `/ia colony relocate preview`、`/ia colony relocate confirm <UUID>` | 原工程所有者在同天体新站提交有偿迁址。[费用与条件](colony-industry.md) |
| `/ia tanker launch <x y z> <站UUID>`、`/ia tanker recover <x y z>`、`/ia tanker status`、`/ia tanker refuel` | 油船发射、返场回收、站仓查询和载人船加注。需货运权，载人船仅驾驶员可加注 |
| `/ia s50 dock <站UUID>`、`/ia s50 leave`、`/ia s50 board`、`/ia s50 return` | 驾驶员请求 P3 泊位或返航，获准乘员出入站。[站船流程](flight-tanker-and-crew.md) |
| `/ia vessel hull spares`、`/ia vessel hull breakup`、`/ia vessel hull commission` | 船主管理备件、预览自动解体或申请残骸回收。[确认与费用](64-belt-hazards.md) |

### 殖民工程

按右方括号键 `]` 或双手空着潜行右击自己的收货总线也能打开面板。以下操作两版均可用。目标、交付清单和生产条件见[从第一张订单到第二母港](colony-industry.md)。

| 指令 | 用途 |
| --- | --- |
| `/ia colony gui` | 打开工程面板 |
| `/ia colony`、`/ia colony status` | 查看进度和附近厂区状态 |
| `/ia colony charter`、`/ia colony subscribe` | 在地球轨道母港立项，再登记用于签收的普通收货总线 |
| `/ia colony release`、`/ia colony clear` | 解除当前总线或全部登记。保留已安装材料和落点 |
| `/ia colony drill`、`/ia colony second` | 开始 UV 保供演练，或指定非地球轨道的第二母港 |
| `/ia colony deploy` | 瞄准落点附近本人已通电的维护站，投运前哨 |

### 空间站

| 两版通用 | 用途 |
| --- | --- |
| `/ia station directory [page]` | 打开目录，页码从 0 开始 |
| `/ia station directory type <id> <type>` | 设置站点用途，可选 general、industry、cargo、science、magic、lunar、supply、shipyard、trade |
| `/ia station directory freight <id> <page>` | 查看站点货运 |
| `/ia station directory route <id> <route> <enabled>` | 按站点和航线 UUID 启停航线，填 true 或 false |
| `/ia station <id> select` | 选择目的站 |
| `/ia station <id> site` | 检查站区范围与邻站冲突 |
| `/ia station <id> rename <name>` | 修改显示名，支持中文和空格 |
| `/ia station <id> grant\|revoke <role> <player>` | 授予或撤回 visitor 参观、crew 乘员、engineer 工程、cargo 货运权限 |
| `/ia station <id> team on\|off\|own` | 开关 FTB Teams 共享，或将站点交由团队持有 |
| `/ia station <id> transfer <player>` | 向指定玩家发起转让 |
| `/ia station <id> accept\|cancel` | 接收方确认，或由发起方取消 |
| `/ia station risk [status]` | 查风险、受损位置和维修工单 |
| `/ia station risk align` | 调整姿态 |
| `/ia station risk install\|enable\|disable\|uninstall` | 管理自动维修机器人 |
| `/ia station risk deposit\|withdraw` | 存取维修备件 |

**Forge 1.20.1** 用 `/ia station` 列出站点编号。以下操作在 `/ia station <id>` 后追加。

- `status <player>` 查询该玩家的个人权限和团队访问状态。
- `refit` 改装，`archive` 归档，`restore` 恢复。
- `retire` 显示确认提示，`retire confirm` 执行退役。

**NeoForge 1.21.1** 用 `/ia station` 查看站况，`/ia station list` 列出编号。

- `/ia station visit <player>` 选择访问对象，`/ia station home` 结束访问。
- `/ia station [<id>] commission|supply|moon|earth` 依次用于安装转移级、补给、调往月轨和返回地轨。此版的 grant、revoke 和 team 也可以省略站点编号。团队接管确认用 `team confirm`。
- `/ia station <id> status|seal|unseal` 查看站况、封存或解封。
- `/ia station <id> strip|decommission|relocate confirm` 分别执行拆解、退役或迁移。三项都需要在末尾加 `confirm`。

### 飞行、太空电梯与登月

| 版本 | 指令 | 用途 |
| --- | --- | --- |
| 两版 | `/ia flight passenger <player>` | 邀请乘员 |
| 两版 | `/ia flight disembark\|berths\|return` | 下船、查泊位或返航 |
| Forge | `/ia flight launch\|cabin\|seat` | 发射、进入舱内或回座 |
| NeoForge | `/ia flight board <pilot>`、`/ia flight uninvite <guest>` | 登船或撤销邀请 |
| NeoForge | `/ia flight luggage load\|unload` | 装卸行李 |
| 两版 | `/ia elevator shuttle list\|cancel`、`/ia elevator shuttle book <destination>` | 查班次、取消或预订 |
| Forge | `/ia elevator board\|exit`、`/ia elevator invite\|revoke <player>` | 进出电梯或管理邀请 |
| NeoForge | `/ia elevator`、`/ia elevator <id> grant\|revoke <player>` | 查看线路、管理独立线路权限 |
| NeoForge | `/ia lunar deploy\|status\|exit\|sample\|board\|return\|cargo` | 部署着陆器、查任务、出舱、取样、登舱、返回母站、打开货仓 |
| 两版 | `/ia satellite load <x> <y> <z>`、`/ia satellite unload <x> <y> <z>` | 在 LP-1 旁填主控坐标，装入或取下 L-10 的追溯指南针 |
| 两版 | `/ia satellite service <飞船 UUID>` | 中继停发后，机主在原 LP-1 八格内手持红石维护 |
| 两版 | `/ia s50 collect` | 有货权的玩家在目标站主控八格内领取 S-50 签收的物品。背包放不下的可下次领取 |

### 远征与实体飞船

携带轨道航图仪时输入 `/ia expedition` 打开远征界面。直接指定目的地用 `/ia expedition <目的地>`，按 Tab 选择服务器注册的航线。科技、载具和补给条件仍须满足。

- 内行星、小行星带与谷神星可选 `mercury`、`venus`、`mars`、`belt_survey`、`ceres`。
- 外太阳系可选 `jupiter_orbit`、`io`、`europa`、`ganymede`、`saturn_rings`、`enceladus`、`titan`、`pluto`。
- 系外目的地为 `proxima`、`barnarda_c`。

| 指令 | 用途 |
| --- | --- |
| `/ia expedition scan [far\|deep]` | 选择扫描范围 |
| `/ia expedition invite <guest>`、`/ia expedition join` | 邀请或加入远征 |
| `/ia expedition depart\|helm\|rescue\|cancel\|return` | 出发、接管、救援、取消或返航 |
| `/ia expedition weather` | 查询当前天体的天气 |
| `/ia vessel`、`/ia vessel status` | 查看实体飞船信息 |
| `/ia vessel first\|second\|assemble\|restore` | 标记两角、实体化或恢复方块。已绑定的船体恢复前先确认回收限制 |
| `/ia vessel enter\|exit\|bind\|align\|helm` | 进出、绑定、对正或驾驶 |
| `/ia vessel allow\|revoke <player>` | 管理船员权限 |
| `/ia vessel thrust\|spin <x> <y> <z>` | 三轴推力或旋转，每轴范围为 −1 到 1，例如 `/ia vessel spin 0 0.2 0` |
| `/ia vessel brake\|coast` | 刹车或滑行 |
| `/ia vessel hull [repair\|shield\|drone]` | 查船损、维修、护盾或无人机 |
| `/ia vessel hull rescue` | 船体失能后，乘员从舱内撤离 |
| `/ia vessel hull salvage` | 失能满 60 秒，船主在配对母港旁预览回收，需建造和货运权限 |
| `/ia vessel hull salvage confirm` | 预览后 30 秒内确认。成功后永久退役，详见[船损与救援](64-belt-hazards.md) |
| `/ia vessel hull spares` | 船主在舱内或原母港查询备件仓，使用 `deposit 数量` 存入修补片，`withdraw 数量` 取出 |
| `/ia vessel hull breakup` | 船主在舱内预览自动解体，30 秒内用 `breakup confirm` 启用。结构归零前可用 `breakup cancel` 关闭 |
| `/ia vessel hull commission` | 船主在原母港预览解体残骸回收。备件仓须有 4 片修补片，30 秒内运行 `commission confirm`，回收成功后扣料 |
| `/ia salvage fracture`、`/ia salvage spin`、`/ia salvage split` | 取下天然碎片、逐次转向或分裂 |
| `/ia salvage ruin` | 整体搬动支持打捞的完整遗迹托架 |
| `/ia salvage [status]` | 查看打捞状态 |
| `/ia salvage cut\|tow\|hold\|turn\|preview\|place` | 切割、牵引、固定、转向、预览或放置 |
| `/ia salvage cargo\|strip\|unload\|dispatch` | 货物、拆解、卸货或派发 |

### 工作流与可选内容

- `/ia workflow open` 打开工作流。用 `/ia workflow grant|revoke <player> <right>` 分配或撤销 view 查看、edit 编辑、publish 发布、operate 操作权限。
- `/ia workflow history` 查看历史。用 `/ia workflow restore <revision>` 还原版本。
- `/ia alfheim return` 和 `/ia rift return` 用于对应魔法旅程返程。
- 安装文明附属后，按邀请中的 `/ia crew accept <commander> <offer>` 接受邀请。两个 UUID 来自邀请消息。Forge 另有 `/ia crew [message]` 和 `/ia errand [message]`，用于队伍订单和居民委托。

## OP 指令

**权限等级 2 及以上。** 天体时钟会影响全服，船损演习会造成真实损伤，测试设施可能写入世界。建议在独立测试存档中运行演习和设施生成指令。

| 两版通用 | 用途 |
| --- | --- |
| `/ia op` | 查看本服可用的管理分支 |
| `/ia op integration` | 检查联动状态 |
| `/ia op progression <tier>` | 查电压阶段，例如 EV |
| `/ia op terrain status\|refresh` | 检查或刷新地形图集 |
| `/ia op celestial status\|environment` | 读取星历或环境 |
| `/ia op celestial observe <body>` | 观测天体，可用 Tab 选标识 |
| `/ia op celestial surface <body> <latitude> <longitude>` | 查询地表，纬度 −90 到 90，经度 −180 到 180 |
| `/ia op celestial time <seconds>`、`/ia op celestial pause true\|false` | 设置天体时间或暂停、恢复时钟 |
| `/ia op expedition weather preview\|clear` | 演示天气效果、结束演示 |
| `/ia op vessel hull drill` | 触发本船演习，会造成真实船损 |
| `/ia op vessel conflicts` | 列出隔离船籍 |
| `/ia op vessel conflicts <船籍 UUID>` | 预检内外船体与交接日志。配对船和不能证明只有一份完整船体的情况需人工对账 |
| `/ia op vessel conflicts <船籍 UUID> confirm` | 复核后恢复符合条件的船籍状态，不重放库存 |
| `/ia op bandfolk list\|payday`、`/ia op bandfolk spawn <profession>` | 文明附属的居民列表、发薪与生成 |
| `/ia op bandfolk loyalty <target> <value>` | 文明附属的忠诚度调整，范围 0 到 100 |

### Forge 测试与诊断

以下路径都接在 `/ia op` 后面。普通发射仍用 `/ia flight launch`。

| 路径 | 用途 |
| --- | --- |
| `flight site\|board` | 生成测试发射场或直接登舱 |
| `flight test coast\|orbit\|reentry\|chutes\|landed` | 切换测试飞行阶段 |
| `transition status\|kit\|launch\|return` | 跨维度测试 |
| `hv fixture\|status`、`hv verify start\|resume` | 建立 HV 测试场或执行分段验证 |
| `hv action <x> <y> <z> <action>` | 操作附近的 HV 机器 |
| `industry verify` | 校验工业配方 |
| `lunar fixture\|rendezvous_fixture\|status\|persisted`、`lunar verify start\|resume` | 登月、交会与存档验证 |
| `bandfolk decision <target>` | 文明附属的居民决策诊断 |

以下分支还需在服务端 JVM 开启对应开关。默认关闭时不会出现在可用指令树里。

| JVM 参数 | 接在 `/ia op` 后的路径 |
| --- | --- |
| `-Dastra.station.fixture=true` | `station build\|respawn\|hold\|verify\|inspect\|photo` |
| `-Dastra.mining.fixture=true` | `mining build\|dry\|ore\|fluid\|inspect\|showcase\|photo` |
| `-Dastra.lunar.clientFixture=true` | `lunar client setup <player>`、`lunar client status`、`lunar client station_supply <station>`、`lunar client ground 0\|1` |
