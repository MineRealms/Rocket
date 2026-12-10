# 月球与火星的六处文明遗址

六处设施会在 GCYR 行星的新区块中生成。同一颗星球上的三类设施共用一套间距网格，每个候选位置最多生成一处。玩家可以沿地表标记找到入口，下行探索，并把两地的发现用于 EV 装配。已有存档可以前往尚未生成的区块寻找。

| 地点 | 在哪里找 | 可以做什么 |
| --- | --- | --- |
| 月面镜阵 | 月海或月球平原的浅色反射翼，旁边有梯井 | 进入档案室，避开镜阵哨兵。补缝机会靠近定向盘。右击两侧定向盘，让箭头指向中央档案台，再右击档案台，取出远古光学校准件。 |
| 火星地下泵站 | 火星峡谷溪地或荒地的铜制龙门架，梯井通往地下 | 向工程师询问故障。将两只汇流阀转向泵控台，手持铜锭右击控台，更换密封圈。修复时可取得陶瓷滤膜。取水后再操作泵控台可重新注满集水槽。附近的运冰工会用一份面包换三团黏土。检修通道内有裂隙伏击兽。 |
| 月蚀回廊 | 月海或平原的月牙拱门，下方为三廊正殿 | 用行星调查手册拓印碑文。若装有 TC4，将魔导透镜拿在另一只手再拓一次，可读到隐藏译注。靠近镇守像时留意张开的石甲，潜行或退至五格以外可消除警戒。 |
| 月震干涉测阵 | 月面双塔和地下读数室 | 用旧镜阵的光学校准件右击记录仪，再用手册抄录两间振子舱的读数。校准件可以带走。 |
| 火星冰库商栈 | 极冠或峡谷的防雪棚 | 在冷库铲取雪样，手持雪球核验货单。登记后，账房用一个烤马铃薯换四块火星圆石。 |
| 火星矿井通风站 | 荒地或峡谷的成对风井 | 下井送电，操作拉杆旁的通风调速器。检修员用四支火把换四块火星圆石。 |

用一本书、一份纸和一块木炭合成行星调查手册。拿手册右击设备记录资料，右击空气可翻阅。手册和遗址勘测仪分持两手时，勘测仪只显示本册未记录的设施。地质参考、建材配方和各地点的材料用量见[行星原料与文明建筑用材](40-planetary-materials.md)。

镜阵和泵站各自只发放一次实物奖励，同服玩家共享其修复状态。装有 GTCEu 时，EV 装配机可以将陶瓷滤膜、望远镜、HV 传感器和两块不锈钢板组装为遗址勘测仪。远古光学校准件作为校准工具保留。右击勘测仪会显示八个区块范围内最近的已加载遗址起始区块所对应的遗址坐标。

## 开发服定位

在启用命令的世界中执行以下命令可从当前坐标对应的行星位置开始搜索。

```mcfunction
/execute in gcyr:luna run locate structure immersiveastra:lunar_mirror_array
/execute in gcyr:mars run locate structure immersiveastra:martian_pumping_station
/execute in gcyr:luna run locate structure immersiveastra:lunar_occult_cloister
/execute in gcyr:luna run locate structure immersiveastra:lunar_interferometer
/execute in gcyr:mars run locate structure immersiveastra:martian_ice_exchange
/execute in gcyr:mars run locate structure immersiveastra:martian_ventilation_works
```

月面考古和火星地下探索参考了 Galacticraft 对月球村落、地牢和火星地底空间的安排。镜阵、泵站、设备、居民及生物使用本项目原创结构和素材。[Galacticraft 月球](https://galacticraft.mods.wiki/wiki/Moon) · [Galacticraft 火星](https://galacticraft.mods.wiki/wiki/Mars)
