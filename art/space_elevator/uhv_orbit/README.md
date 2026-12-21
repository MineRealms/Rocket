# Kepler · UHV 轨道站

Forge 1.20.1 与 NeoForge 1.21.1 读取同一份轨道施工表。以轨道锚点为原点，Blender Z 对应游戏高度。玩家通行面位于 −12、+26、+49 格。保持轨道主控在 (0, 26, −83)，八条车道沿用电梯运行时的位置。

## 重建

在仓库根目录执行。建议使用 Blender 5.2。首行只生成独立的方案场景。后续三行生成游戏资源并检查方块共面。

```powershell
$o = 'art/space_elevator/uhv_orbit'
blender -b --factory-startup --python-exit-code 1 -P "$o/build.py" -- "$PWD/.local-cache/kepler"
blender -b --factory-startup --python-exit-code 1 -P "$o/export_kepler.py" -- "$PWD/.local-cache/kepler"
py "$o/collisions.py"
py "$o/check_game.py"
```

- 导出器复用相邻 uhv、uv 的建模工具。方块生成脚本 orbit_cells.py 输出 heavy_kepler.json。施工顺序按区块与编码确定，调整顺序或材料编码时需要兼容已有施工游标。
- 站体模型从区块施工表裁掉重合面，写到 compiled/heavy_station 的 he_kepler 分区。保留地面分区和原有动态车厢、滑门、导轨、工业模块。材质使用现有 512 像素 PBR 图集布局。主体包围盒外超过 56 格切换到远景。
- collisions.py 只重建 heavy_orbit 的补充碰撞，包括立柱、舱口、太阳翼、平台和阶梯。主体地板与爬梯由真实方块提供碰撞。细小道具不逐件生成碰撞。
- 新施工单使用 Kepler 布局，旧施工单保留旧的方块顺序。没有自动拆除旧站或覆盖玩家放置的方块。客户端重型站体模型共用同一份清单，旧站的方块与新模型可能对不齐。建议在测试副本中新建轨道站检查。
- 上层管制屏、航班屏和维修臂是展示模型。Blender 预览中已安装的工业舱和泊位状态由游戏按实际安装和调度状态显示。
