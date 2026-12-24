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

## 伙计的动态脸

运行 `py -3 art/fauna32/bandfolk.py` 可单独重建五套伙计底图。沿用宽臂玩家的 64×64 UV，默认 32× 图集实际为 128×128。重建完整图版时，`weave.py` 也会把配套底图分别写入经典 16× 和新版 32× 的资源包。

资源包可按职业选择适配。在 `assets/bandfolk/textures/entity/` 保留静态 `hand_*.png`，并在同一包的 `acting/` 子目录提供同名底图。给动态眉、眼和嘴留出空位，保留鼻子、镜架和胡须。左上角空白区域按 64×64 UV 从 (0, 0) 开始，每行八格，依次放眉色、眼线、眼白、虹膜、高光、唇色、口腔、舌色、红晕、眼皮和泪光。每格在 32× 图集上占 2×2 像素。若只覆盖静态皮肤，客户端保留该皮肤和肢体动作。远景及关闭动画时也使用静态皮肤。

## 单独使用伙计 16× 皮肤

`weave.py` 会在 `.local-cache/p1` 额外生成 `Bandfolk-Hands-16x.zip`。将它与 `Immersive-Astra-Proxima-16x.zip` 和 `Immersive-Astra-Frontier-16x.zip` 一起启用，其余角色沿用默认贴图。若启用整套 `Astra-fauna-classic.zip`，未声明适配的旧外星皮肤保留原脸。星际银行家在所有配置下都沿用原脸。

## 素材来源

外星居民直接使用原图集上的颜色绘制动态眼睛、眉毛和目镜。沿用相同 UV 与颜色取样位置时，在资源包内保留 `assets/immersiveastra/textures/entity/resident_faces.v1`。Forge 自带的比邻星与星际居民 16× 包及此处生成的 32× 包已包含该文件。使用另一套五官布局时省略它，游戏会保留人物的自定义脸和肢体动作。取色位置和各族面部图形见 [AlienFace.java](../../forge/src/main/java/cn/minerealms/ImmersiveAstra/civilization/AlienFace.java)。

新皮肤按部件和 UV 面绘制。旧皮肤按原路径归档以便比较。月球村民沿用原项目中的 Galacticraft Legacy 几何，保留 [MIT 许可](../../forge/src/main/resources/META-INF/licenses/Galacticraft-Legacy.txt)。
