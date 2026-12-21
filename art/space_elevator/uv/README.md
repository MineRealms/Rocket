# UV 太空电梯和轨道站

`export_uv.py` 是普通型（UV）地面站、轨道站和动态部件的导出入口。Forge 1.20.1 与 NeoForge 1.21.1 共用这一套 GLB。重型（UHV）沿用原有模型和碰撞。如果还需运行上级目录的旧导出流程，请在该流程结束后重新执行本目录的导出和校验，避免旧版普通型资源覆盖本次结果。

## 重新生成游戏资源

在仓库根目录运行。需要 Python 3、Blender 5.2 及仓库内原有的模块 OBJ、站点清单和碰撞库。导出在独立后台进程中运行，保留重型及其他设备的数据。

```powershell
$uv = 'art/space_elevator/uv'
blender -b --factory-startup -t 6 --python-exit-code 1 -P "$uv/export_uv.py"
py "$uv/service_ladder.py"  # Python + Pillow
py "$uv/check_pod_faces.py"
py "$uv/check_routes.py"
py "$uv/validate.py"
py "$uv/check_block_faces.py"
```

- `base.py`、`deck.py`、`guard.py` 和 `patch.py` 定义地面站。格雷多方块负责机壳、接口和控制器。可安装的地板下有内缩底板，避免护栏悬空。升降口与爬梯井留空。
- `service_ladder.py` 生成独立的检修梯方块模型、朝向和三张 32×32 贴图。由站体安装，两个加载器分别提供 climbable 标签。Blender 预览不参与安装。
- `check_pod_faces.py` 在 12 个客货舱和门模型内部按朝向和标高分组，用分离轴检查同向三角面。只检查轴对齐的面，不包含运动时不同模型之间的交叠。走道顶面位于 0，承力板顶面位于 −0.08。
- `rail.py` 定义两排五列刚性导轨、车体和对开门。保留旧资源名 `standard_cable_32m` 以兼容已有加载器。每段 32 格，提供三级细节。四列客舱靠负 Z，四列货舱靠正 Z。车道按 01/02、03/04、05/06、07/08 配对。舱门单侧滑动 1.16 格。
- `orb.py`、`crown.py`、`underside.py` 和 `stairs.py` 定义主舱、太阳翼、下层站台及两段折返楼梯。主舱地板相对高度 +1，乘降层为 −10。每段楼梯 11 级，每级半格。装配、提取、采矿模块分别从格雷控制器读成型状态，`bridgeart.py` 组合其外壳和顶部设备。
- `export_uv.py` 在 `forge/src/main/resources` 内更新 22 个站体分区、18 个动态部件、站体清单、两个调色板和 `data/immersiveastra/elevator_collision.json`。Blender 使用 Z 轴向上，输出 GLB 的位置为 (x, z, −y)，加载器再转换到游戏坐标。碰撞数据直接使用游戏轴序。
- `validate.py` 检查索引、包围盒、纹理、舱体原点、重复段长度和台阶标高。它不替代实机移动或渲染检查。

## Blender 预览

预览用的格雷贴图来自本地依赖。运行时由游戏提供真实方块。预览工程会打包贴图并显示全部三个扩展模块，时间轴第 1 至 4 帧切换机位。

```powershell
$uv = 'art/space_elevator/uv'
$dest = (New-Item -ItemType Directory -Force 'build/uv-preview').FullName
py "$uv/textures_gt.py" 'forge/libs/gtceu-1.20.1-7.5.3.jar'
blender -b --factory-startup --python-exit-code 1 -P "$uv/preview_ground.py" -- "$dest"
blender -b --factory-startup --python-exit-code 1 -P "$uv/preview_orbit.py" -- "$dest"
```

## 游戏复测

1. 使用隔离存档和开启高等级内容的格雷配置。构建并启用 UV 地面站，安装通道。由外侧踏步进大厅，检查爬梯井和 01 号乘降口。
2. 完成轨道站后，在其东、西、正 Z 三个接口分别搭建装配、提取、采矿多方块。检查外壳随成型状态显隐。
3. 从下层客运站台走到折返楼梯，经过中间平台后进主舱。确认玩家连续上升 11 格，途中不被扶手卡住。核对普通渲染和 RocketFlow 中的门牌、导轨、车门与站台。
4. 用仓库的 `orbital_freight` 专服夹具运行 `elevatorcrew` 阶段，核对客运往返、物品与流体运输、施工受阻修复、紧急恢复及存盘退出。

## 竖向拉丝与 PBR

金属使用模型局部竖直轴在面上的投影来确定拉丝方向。近水平面改用站体前后轴。为了在斜光下保留细密拉丝和涂层微粒，这套专用模型图集采用 512×512 像素，每种材质占 128×128，边缘各留 4 像素。格雷实体方块沿用原有纹理。

`surfaces.py` 按固定坐标生成颗粒。钢、深色合金、铜的细纹沿竖向缓慢变化。漆面颗粒反映在基础色、粗糙度和微法线上，玻璃与灯带单独处理。四张图随每个 GLB 嵌入，包含 sRGB 基础色、sRGB 自发光、线性 ORM（红为环境遮蔽，绿为粗糙度，蓝为金属度）和切线空间法线。Blender 预览通过 `preview_materials.py` 使用同一组贴图。

Forge 1.20.1 可在 RocketFlow 的资源包材质选项中选择 labPBR（`RP_MODE=3`），并开启 AssimpLoader 的 PBR 和 Oculus 材质支持。普通渲染器仍可读取基础色细节。NeoForge 1.21.1 当前的简化读取器主要使用外部基础色图集，未验证完整光照效果。

## 游戏方块与模型交界

导出时 `block_shell.py` 按普通型多方块布局建立表面网格，从模型面裁掉与真实方块重叠的区域。工业舱保留外饰、导视和设备，内侧天花板、墙面、门框与地板交给格雷方块。导出前的预览工程仍保留替代机壳，游戏资源单独裁剪。修改方块布局后需同步更新网格并运行 `check_block_faces.py`，它直接读取 GLB 三角形，检查地面通道安装前后、轨道站、三座工业舱和三个转向后的接口。检查范围为轴对齐方块面与模型面的共面重叠，不覆盖任意玩家新增方块或光影反射。
