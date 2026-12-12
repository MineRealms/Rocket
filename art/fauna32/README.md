# 32× 生物皮肤和 Blender 图版

[生物图鉴与路线图](../../docs/42-planetary-frontier.md) · [内嵌贴图的 Blender 工程](Astra-Fauna-AB.blend)

## 查看

打开工程后在时间轴切换第 1～7 帧。顺序为月球、火星、金星、水星、比邻星 b、伙计和新生物。按小键盘 0 切换相机，F12 以 Cycles 渲染当前图版。相机对照组共用正交投影、光照和网格来源。每个生物单独按长度或高度较大的一边缩放取景。帧 7 是新生物的正背面。游戏内动画仍由 Java 实现。

`original/` 存放主模组改版前的 39 张图，`bandfolk/` 保存独立文明模组的 6 张旧皮肤。两个模块随 JAR 默认使用新贴图。重建工具会另存两个 1.20.1 资源包，放入客户端的 resourcepacks 文件夹后在资源包菜单启用其中一个即可对照。两个包只包含有旧版可比较的这 45 张图，三种全新生物始终使用新版。

## 重建

从仓库根目录执行。需要 Python 3.10+、Pillow、JDK 17+ 和 Blender 5.2，默认字体为 Windows 微软雅黑，可用 ASTRA_CJK 和 ASTRA_CJK_BOLD 环境变量提供替代字体路径。

```powershell
py -3 art/fauna32/weave.py
blender --background --factory-startup -t 5 --python-exit-code 1 --python art/fauna32/studio.py
py -3 art/fauna32/plates.py
```

1. 先运行任何需要的旧素材生成脚本，最后再执行 weave.py。它将 45 张新版直接写入两个模块的正式资源目录，并在 .local-cache/p1 生成 Astra-fauna-classic.zip、Astra-fauna-32x.zip 和 geometry.json。三种 P1 新模型图集由 tools/build_venus_city.py 与 tools/build_orbital_salvage.mjs 维护。
2. geometry.py 从模型类抽取构造体，用一个记录方块尺寸、UV、膨胀量与父子节点的 Java 构建器执行。只对可信项目源码运行。改动渲染器签名或模型 API 时需同步检查提取规则。文明子模组沿用宽臂玩家模型，bandfolk.py 记录其基础层布局和服饰。
3. studio.py 在 .local-cache/p1 生成可编辑工程和透明原图。复核后把该目录中的 Astra-Fauna-AB.blend 复制到本目录。plates.py 生成 docs/validation/fauna32 下的图版，按组对比同一姿态。画面未包含手持物、护甲、游戏粒子、动态光源或光影包。

## 素材来源

新皮肤按部件和 UV 面绘制。旧皮肤按原路径归档以便比较。月球村民沿用原项目中的 Galacticraft Legacy 几何，保留 [MIT 许可](../../forge-1.20.1-47.4.29-mdk/src/main/resources/META-INF/licenses/Galacticraft-Legacy.txt)。
