# 方形低面数火箭

更新：2026-12-07。当前运行资源改为 `saturn_square.json`。旧曲面生成器、资源和 Blender 工程保留，供比较和回退。

## 构型

箭体约 128 格高，一级和二级截面 14×14，三级 10×10，指令舱 8×8。每级使用四面连续平板，级间和鼻部使用平面收口，尾翼为有厚度的三角翼。没有用小方块拼出圆柱或圆锥。

保留五机一级、五机二级、单机三级、SPS 服务舱、四片独立适配器、逃逸塔、独立舱门与内舱。喷管使用八边截面、两个轴向段及内衬和唇口，其余箭体保持明确的方形轮廓。

近看细节包括：

- 分离锁与锁带、级间连接框、黑色姿态识别条带。
- 长输送管、固定卡箍、地面供给接口、检修蒙皮与铆接纹理。
- 发动机万向支架、泵体、供给管、折管及执行机构。
- 服务舱散热板、天线与四组 RCS；指令舱 RCS 移到外露的方形舱角。
- 五处真实窗洞、内外壁、可转动舱门、三座椅、约束带、三块实时仪表屏。
- 原创 `ASTERION / S-01..03` 标记、警示条纹和工业材质图集。

细线、铆钉和静态标记放入贴图；独立几何用于轮廓、分离、活动和近处设备。原有方形发射架继续使用。

## 面数

以下均为三角面，长方体按 12 面计入，不能只统计额外网格。

| 资产 | 三角面 |
| --- | ---: |
| 旧曲面版，全部飞行及回收部件 | 73,224 |
| 方形版，组装待发射状态 | 5,462 |
| 方形版，全部飞行及回收部件 | 6,010 |
| 方形版，隐藏的降落伞与回收设备 | 548 |

相同的全部部件统计口径下降约 91.8%。全部静态模型共 22 个按部件、纹理和透明性划分的批次，继续使用已有静态 GPU 缓存；不把该数值当作整帧 draw call 或帧率保证。

降落伞各有四根连续三棱柱绳，连接舱顶挂点和伞缘。伞衣有分开的内外表面及封边，从下方也能看见。移除窗洞内部重复封边，并将发动机甲板内缩，减少共面闪烁。主伞和减速伞阶段分别设置取景中心与默认相机距离。

## 运行接口

保留 20 个部件 ID、98 个硬点、根坐标 Blender Z113，以及现有座椅、眼点、屏幕和舱门出口坐标。分级、SLA 展开、主机、SPS、RCS 和舱门沿用原有状态机和硬点驱动，没有把任务烘成 Blender 动画。

返回舱着陆探测改为覆盖旋转包围盒在地面的投影，包含方形舱角；随姿态更新范围。直立本体仍按局部半尺寸 `(4,3,4)` 保守约束，没有实现外露设备的完整刚体碰撞。

## 文件与复现

- Blender 源文件：`art/spacecraft/square/asterion_square.blend`，场景 `ASTERION_SQUARE_MASTER`。
- 时间轴：1 为总装，45 为舱门和适配器打开，100 为分解布置。此动画仅供结构检查。
- 生成器：`tools/build_square_spacecraft_assets.py`。
- 校验器：`tools/validate_square_spacecraft.py`。
- 实机资源：`assets/rocketmod/spacecraft/saturn_square.json`、`square_atlas.png`、`square_panels.png`。
- 面数及闭合检查：同一 Blender 目录的 `asset_manifest.json` 和 `capsule_enclosure_validation.json`。
- 预览：总装、发动机、一级细节、CSM、舱内、分解图均位于该目录。

```powershell
# 仓库根目录：只重新导出运行资源并检查接口
python tools/build_square_spacecraft_assets.py
python tools/validate_square_spacecraft.py

# 在 Blender 中生成工程和预览；按本机安装路径调用 blender.exe
blender --background --factory-startup --python tools/build_square_spacecraft_assets.py -- --render

# Forge 工程目录
.\gradlew.bat compileJava jar renameJar --offline
```

## 验证范围

已执行导出资源独立检查：部件、名称唯一性、索引、三角面退化、绕序和法线、UV、贴图文件、主机 5+5+1/SPS/RCS 数量、推力方向、铰链和座舱接口。生成器还检查关闭舱门、包含五处玻璃的压力舱外包络，开放或非流形边为 0。Blender 预览已生成并检查。

Java 编译与 jar 打包已通过。用户随后要求继续开游戏测试，已在可见的 Forge/Oculus 客户端完成一次自然升空、跨维度、入轨、返航及落地；另验证了真实客户端控制包的长按出舱流程。开伞复查使用专门调试状态，不作为第二次完整自然任务。截图、运行版本、FPS 和未完成项见 [实机记录](15-square-runtime-validation.md)。
