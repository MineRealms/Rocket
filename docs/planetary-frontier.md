# 三颗星球的探索与农业

> 2026-12-12 的原始审计统计了 13 种自然生成生物。现有刷怪表和美术对照见[行星文明与生态路线图](42-planetary-frontier.md)。

已有存档请前往未生成过的区块。新聚落、井下盐泥带、森林和遗迹通过世界生成加入。旧火星工站的陶币采购直接生效。本文图片从结构模板与像素素材离线绘制，查看游戏内灯光、动画和轮廓请以客户端为准。

| 世界 | 建议的第一站 | 可以带走的东西 |
| --- | --- | --- |
| [火星](mars-city-redvault.md) | 沿琥珀色方塔进入赤穹城，向穹园社换种子，在四个行会间跑一次商路 | 盐薯、灯笼果、陶币与盟印 |
| [水星](mercury-frontier.md) | 到巡日调度台换隔热陶瓷套环，再去修复自动分选矿场 | 虹晶砂、虹彩釉砖、弧光灯 |
| [比邻星 b](proxima-frontier.md) | 在林帷种庭拿到种契结，带着霜灯菌去找永夜灯驿 | 长夜菌饼、暮光莓、霜灯菌和可再生的垂帷木 |

![赤穹城剖面](validation/frontier-p0/redvault.png)

## 火星温室

在火星荒地、峡谷或极冠的天然洞穴寻找浅色盐斑和发光果藤。盐泥带依附在火星岩上。成熟植株可以空手右击采收。灯笼果可以拆成两枚种子，盐薯本身可种。想保留植株就空手采收，想搬迁就打破作物带走种子或块茎。

![第一排灯笼果，第二排盐薯，下两排为盐泥、水培槽与食物](validation/frontier-p0/farm.png)

| 种植地 | 要求 | 生长 |
| --- | --- | --- |
| 火星盐泥 | 火星，有顶遮蔽，不能直视天空 | 可在黑暗中缓慢生长 |
| 湿润耕地 | 水分大于零，亮度至少 9 | 可带回其他维度种植 |
| 火星水培槽 | 还有储水，亮度至少 9 | 每轮成熟消耗一格水，随机生长机会为耕地的两倍 |

用水桶右击水培槽补四格水并取回桶。用冰块可补两格，上限四格。空手查看余量，比较器从空到满输出 0、4、8、12、15。水耗尽时作物停止生长，骨粉也不能跳过缺水条件。已有的火星栽培灯可以给地下种植区补光。

GT 组装机用四块火星盐泥、四块不锈钢板、四块聚乙烯板、MV 电动泵、MV 电路和 1,000 mB 水组装四个空槽。设备使用 120 EU/t，耗时 200 刻。

## 食物与可选联动

不装 GTMFO 时，烤制盐薯后就能在工作台制作炖菜或夹饼。炖菜需要碗、焗盐薯、灯笼果和胡萝卜，夹饼需要面包、焗盐薯和灯笼果。把暮光莓、灯笼果和糖合成两份暮光双果卷。工作台拆分一枚盐薯得到两份薄片。

检测到 [MineRealms 的 GTMFO](https://github.com/MineRealms/GregTechModernFoodOption/tree/ad291ad3df97430b30bad5d1452064fa5e6edc5c) 时启用下面六条机器配方。模组 ID 为 `gtmfo`，本次联调采用 0.0.9 的 Forge 1.20.1 源码。机器类型从注册表解析，缺少某个机器类型时跳过对应配方。五类营养系统启用时，食材通过水果、蔬菜、谷物三类标签参与营养计算。

| 设备 | 输入 | 产物 | EU/t | 刻 |
| --- | --- | --- | ---: | ---: |
| 温室，电路 4 | 灯笼果种子、2,000 mB 水 | 6 个灯笼果，返还种子 | 120 | 1,000 |
| 温室，电路 5 | 盐薯、2,000 mB 水 | 7 个盐薯，含留种 | 120 | 1,200 |
| 切片机 | 盐薯 | 3 份盐薯薄片 | 16 | 40 |
| 多功能锅 | 3 份薄片、2 个碗、2 朵霜灯菌、2 个灯笼果、500 mB 水 | 2 碗灯笼果炖菜 | 30 | 160 |
| 多功能锅 | 3 颗暮光莓、3 个灯笼果、糖 | 4 份暮光双果卷 | 30 | 240 |
| 料理组装机 | 2 份切好的圆面包、焗盐薯、灯笼果、霜灯菌 | 2 份赤穹夹饼 | 30 | 100 |

## 水星机械遗迹

![巡日调度台](validation/frontier-p0/solar_dispatch.png)

![自动分选矿场](validation/frontier-p0/sorting_yard.png)

## 比邻星 b 聚落

![林帷种庭与永夜灯驿](validation/frontier-p0/sites.png)

## 在测试世界定位

```mcfunction
/execute in gcyr:mars run locate structure immersiveastra:mars_city_redvault
/execute in gcyr:mercury run locate structure immersiveastra:mercury_solar_dispatch
/execute in gcyr:mercury run locate structure immersiveastra:mercury_sorting_yard
/execute in gcyr:proxima_centauri_b run locate structure immersiveastra:proxima_seed_court
/execute in gcyr:proxima_centauri_b run locate structure immersiveastra:proxima_night_lodge
```
