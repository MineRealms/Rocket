# 弧光 AMR 与太空射击

同时安装 IA 和 TaCZ 后，在创造物品栏的「IA · 探索装备与生态」里拿一把**弧光 AMR**和一组**贫铀合金子弹**。弧光是半自动反器材步枪，弹匣装 5 发，膛内还能留 1 发。它能装瞄准镜，只吃贫铀合金弹。当前没有新增整枪制造配方。

## 给 M95 或 M107 换弹种

1. 将原枪退弹，确认弹匣和枪膛都已清空，等待动作结束。
2. 主手持枪，副手拿一发或一组散装贫铀合金弹。按住潜行并按交换双手键，默认是 Shift + F。
3. 看到切换提示后正常换弹。副手的样弹只用来选择弹种，切换本身不会装填。
4. 想换回普通弹，清空枪后在副手放 TaCZ 的 .50 BMG，重复上述操作。

改膛后原枪的名称、配件和自定义数据随枪保留。贫铀弹版本使用独立的 TaCZ 枪械 ID，退弹会退回对应弹种。默认枪包下，M95 和 M107 贫铀版的护甲忽略比例在原值上提高 15 个百分点，最高提升至 85%。关闭联动或移除模组前，请将这两款枪切回普通弹。

## GT 组装机

| 用途 | 编程电路 | 每批游戏物品 | 产出 |
| --- | --- | --- | --- |
| 弹药补给 | 15 | 铀-238 粉 ×1、钨钢板 ×1、黄铜板 ×2、红色合金粉 ×1 | 贫铀合金子弹 ×10，最多堆叠 30 发 |
| 真空密封 | 30 | 未密封 TaCZ 枪械 ×1、不锈钢板 ×2、橡胶环 ×2、HV 电路 ×1 | 可在真空中开火的原枪 ×1 |
| 太空适配 | 31 | 未改装 TaCZ 枪械 ×1、钛板 ×2、聚四氟乙烯板 ×1、EV 电路 ×1、EV 传感器 ×1 | 加上太空适配标记的原枪 ×1 |

真空密封为 HV，其余两项为 EV，基础用时都是 200 刻。太空适配需要打开配置选项。每次只放一把枪，留出输出槽，等枪出来再拆机器。断电或输出堵塞时先恢复供电或腾空输出槽。

## 在真空中射击

- **先密封。** 未密封的枪在真空中打不响，准星下方会提示。弧光 AMR 和做过太空适配的枪不用再密封。坐在有氧的飞船座舱里，或站在加压舱段内，不算真空。
- **子弹不减速。** 真空中空气阻力降到原来的 1%。失重时子弹沿直线飞，不下坠。
- **注意枪管温度。** 没有空气散热，每次击发升温 4%，每秒散去 10%。到 75% 会提醒，到 100% 锁住，降到 40% 才能再开火，约 6 秒。每分钟 150 发以内可以一直打。霰弹一次击发只算一次。

## 在低重力环境中射击

失重时，连射会让玩家向射击的反方向漂移。武器自带的推力优先，没声明推力的枪按游戏弹种估计。漂浮穿舱时即使用的是游泳姿势，也不会套用卧射的零反推。地面支撑效果随重力减弱。地球和人工重力场保留 TaCZ 原有行为。

弧光在地面站姿下单发反推约为 0.05 格／刻，自由漂浮时约为 0.25 格／刻。太空适配将低重力反推降低 20%，不会增加伤害或射速。实际滑行距离还受碰撞、惯性和移动输入影响。

## 配置

安装 TaCZ 后生成 `config/immersiveastra-tacz.toml`。服务器和客户端使用相同配置，修改后重启。以下是默认值。

```toml
enabled = true
spaceRecoil = true
vacuumBallistics = true
vacuumHeat = true
vacuumSeal = true
gregtechRetrofit = false
```

- `enabled` 控制枪弹数据、切换弹种、配方和射击兼容。
- `spaceRecoil` 控制低重力反推。关闭后只使用 TaCZ 原生反推。
- `vacuumBallistics` 控制真空弹道。
- `vacuumHeat` 控制枪管积热和过热锁定。
- `vacuumSeal` 控制真空密封要求和 30 号电路配方。没有安装 GregTech 时不要求密封。
- `gregtechRetrofit` 控制 31 号电路的改装与减推效果。关闭后旧枪上的标记仍会保留，15 号弹药配方不受影响。

## 枪包与开发

目标接口为 TaCZ 1.2.0-hotfix2。IA 自带枪弹资源，无需手动复制外部枪包。枪和弹的 ID 分别为 `immersiveastra:arclight_amr` 和 `immersiveastra:depleted_uranium_round`。TaCZ 的枪包格式见[枪包文档](https://tacwiki.mcma.club/zh/gunpack/02_first_pack.html)。

[Blockbench 源文件](../../art/arclight_amr/arclight_amr.bbmodel) · [步枪生成脚本](../../tools/build_arclight_amr.py) · [弹药生成脚本](../../tools/build_tacz_ammo.py)

Forge 开发实例可用下面的命令单独映射 TaCZ 和它内嵌的模型库。将 `TACZ_DIR` 环境变量指向含 `tacz-forge-1.20.1-1.2.0-hotfix2.jar` 的目录，在 `forge` 目录执行。

```powershell
.\gradlew.bat -I gradle/cabin-test.gradle -I gradle/tacz-dev.gradle "-Dtacz.dir=$env:TACZ_DIR" "-Dtacz.tests=enabled" :runGameTestServer --no-configuration-cache
```

将 `enabled` 改成 `disabled` 可测试总开关。移除第二个初始化脚本和两个 TaCZ 参数可测试缺少可选依赖时的启动。
