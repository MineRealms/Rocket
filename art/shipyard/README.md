# IA 轨道船队

默认涂装采用瓷白隔热层、银灰金属蒙皮和石墨色机构。机械臂关节带法兰和紧固件，滑轨、龙门和货箱脊梁的管路与相应分段一起运动。识别灯和光伏电池保留功能色。[查看机械臂与管线](service_detail.png)

默认船体与「铸厂」工业涂装共用船坞、装配进度和离坞动画。「铸厂」以客户端资源包切换整套船体，并将船坞设备的珐琅色调一起改为低饱和度的工业配色。禁用资源包即可恢复默认外观。切换不改变服务器配方、货运能力和乘员数量。

| 船号 | 船型 | 设计特征 | 独立模型 |
| --- | --- | --- | --- |
| 06 | EV 轨道探测器 | 双目探头、外露仪器托架、分片光伏翼 | [probe.glb](industrial/ships/probe.glb) |
| 27 | IV 客运穿梭艇 | 分体前窗、红白通勤车厢、顶置通风箱、侧挂工具箱 | [shuttle.glb](industrial/ships/shuttle.glb) |
| 41 | IV 月面着陆器 | 偏置驾驶室、外置贮罐、四点支承脚和液压缓冲杆 | [lander.glb](industrial/ships/lander.glb) |
| 83 | LuV 行星际矿运船 | 双梁底盘、三只编号货箱、作业走台和护栏 | [freighter.glb](industrial/ships/freighter.glb) |

## 资源包

将对应 ZIP 放进整合包实例的 `resourcepacks` 目录，在资源包列表里启用，并放到其他改动同名模型的资源包上方。Forge 需要 AssimpLoader 才能显示完整船体。NeoForge 使用内置的分段 GLB 读取器。

- [Forge 1.20.1](industrial/IA-Foundry-1.20.1.zip)
- [NeoForge 1.21.1](industrial/IA-Foundry-1.21.1.zip)

## 美术源文件

[铸厂预览](industrial/foundry.png) · [默认船队](orbital_fleet.png) · [船坞预览](dry_dock.png)

打开 [foundry.blend](industrial/foundry.blend) 可查看工业款，打开 [shipyard.blend](shipyard.blend) 可查看默认舰船和船坞机械。总览画面按构图缩放。各分段集合保留模型原始尺寸，局部 X 为右舷、Y 指向船首、Z 朝上。月面着陆器沿船坞轴线横置，支脚位于尾端。

`industrial/ships` 是独立展示文件，每个 GLB 内含底色贴图。`industrial/sections` 中的 12 个 GLB 分别对应四款船的骨架、系统、外装。游戏按材质名称开头的编号寻址 32 个横向槽位。默认图集为 4096 × 128，每槽 128 × 128。旧版「铸厂」包每槽 32 × 32，仍能使用相同的归一化 UV。底色图、LabPBR 法线图和高光图分别是 `enamel.png`、`enamel_n.png`、`enamel_s.png`。发光分区 12 到 16 不加颗粒。

用 Blender 5.2 在仓库根目录重新生成资产。

```powershell
blender --background --factory-startup --python-exit-code 1 --python art/shipyard/yard.py
blender --background --factory-startup --python-exit-code 1 --python art/shipyard/industrial.py
```

## 舱壁与观察窗

运行 `python art/shipyard/station_surfaces.py` 生成两版舱壁、玻璃、包覆框材、光伏板和施工臂资源，需 NumPy 与 Pillow。底色、法线和高光都是每面 128 × 128。RocketFlow 的材质模式要选 labPBR，配置文件中的值为 `RP_MODE=3`。未启用光影时靠底色和几何表现明暗。

每格舷窗保存六个邻接方向，每个外露面根据面内四邻居选择 16 种边框之一。组内隐藏公共面，透明区使用一致的颜色和透光率。拆分、重连和加载旧区块时由服务端重算相邻玻璃。新生成器保留原来的总结构格数，观察窗替换对应位置的普通板。直径 7 的圆舱受内弧限制采用 1 × 3 条窗，直径 9 及以上圆舱和方舱采用 3 × 3。旧核心继续保留原来的单窗用料。

工业款参考了[徐工的电影道具车资料](https://www.xcmg.com/aboutus/news-detail-1126711.htm)和[别拉斯的重型矿用车资料](https://belaz.ca/uploads/userfiles/files/history_EN.pdf)。模型、编号和材质由本目录的脚本生成。
