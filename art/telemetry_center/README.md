# 遥测中心

Blender 工程包含独立的外部和控制大厅集合。游戏模型为 `exterior.glb` 和 `interior.glb`。构建脚本同时导出 33 × 25 × 9 格的 GT 多方块布局，入口朝本地 Z 负方向，中心基准面位于楼板底面。机柜、控制台、大屏与顶灯均有对应的真实方块。

在 Blender 后台运行 `build_center.py` 可重建工程、布局和模型。给脚本传入预览目录时会另外渲染外观、入口视角和控制席视角。

```powershell
blender --background --factory-startup --python art/telemetry_center/build_center.py -- preview
```

中心成型且 EV 能源仓供电后，点击任意控制台查看数据。所有者可用上一任务和下一任务切换飞行大屏。其他大屏分别显示发射台、站点和已部署卫星。直接用遥测 Pad 点击有访问权的中心主控进行绑定，此后手持右键打开面板。安装 FTB Teams 的服务端支持由中心所有者切换队伍共享。

客户端配置 `telemetryCenterModels` 默认为开启。两份 Assimp 模型均可用时，客户端只替换蓝图中对应方块的外观。关闭选项、结构失效或模型导入失败时会重建受影响区块的方块外观。硬件、交互、方块碰撞及大屏数据由独立逻辑保留。
