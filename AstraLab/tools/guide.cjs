const path=require('node:path'),fs=require('node:fs')
process.chdir(path.join(__dirname,'..'))
global.window=global
require('../engine.js')
require('../assets/catalog.js')
require('../assets/flight.js')
const html=fs.readFileSync('index.html','utf8')
for(const [,file] of html.matchAll(/src="(systems\/[a-z]+\.js)"/g))require('../'+file)
const {labs}=AstraEngine
const groups=[...new Set(labs.map(x=>x.group))]
let list=[
'# 沉浸式火箭 · 关键玩法与调试目录','',
'双击 [玩法调试台](index.html)。用「系统目录」选择一个玩法，点击任一步就能从这一刻的标准状态开始。','',
'玩法基线为 Rocket 的 '+CATALOG.revision+'，以 Minecraft 1.20.1 Forge 为主。这里按调试目标归纳了 '+groups.length+' 组、'+labs.length+' 个系统和 '+labs.reduce((n,d)=>n+d.presets.length,0)+' 个故障预设。分类与场景是为本次网页整理的，具体依据见各台的「规则依据」。','',
'## 先看整条玩法线','',
'1. 从地面工厂取得密封件、贮箱板和试验件。台架认证后，用 P-01 拿制导数据，L-10 验证入轨，再做 C-20 无人回收与真空试验，取得个人载人资格。',
'2. Forge 的首座 S-0 由无人 C-20 向同一站点分批供料。站内先保气压、供氧与供电，再接工业舱。飞行员需要个人资格和目标站的对应权限。',
'3. 两条相反方向的航线把地面与轨道接起来。材料在本地走 GT 管线。遥测工作流按运单和库存调度，签收与着陆分别核对。扩产后再考虑重型火箭、电梯和行星际货船。',
'4. 从母站出发可转入月球轨道，再换着陆器取样返站。使用航图仪远征其他天体时，母站可以留在原轨道。两条路线分别测试。',
'5. 行星探索从防护、采样和遗址进入矿业与定居。主带则增加实体船、舱外采矿、遗址谜题、货舱拖曳与船损。魔法、文明和武库等内容依赖对应模组组合。','',
'## 三个可马上复现的例子','',
'- [舱段施工](index.html#lab/orbit-cabin) 选「刚好停电」，按「补足施工电量」，再运行到结束。改变半径、形状和机械臂数量，对照截面与耗电。',
'- [热控板工作流](index.html#lab/workflow) 选「缺一块铜板」，把轨道铜板从 3 改成 4，继续到地面收到 4 块热控板。',
'- [母站变轨与登月](index.html#lab/orbit-moon) 选「返航时有货船」，取消货运或扩建占用，继续返航。要从月球表面开始，直接点「取样并回站」。','',
'## 调试与保存','',
'- 顶部按钮选择标准或异常场景。点步骤名称会从标准值计算该步起点，并替换当前输入。保留调参结果时请用「单步执行」或「运行到结束或受阻」。',
'- 允许在任意阶段手动改值，用于注入异常。只复查当前与后续步骤，已执行步骤不会自动重算。换方案前保存快照。撤销可回退最近 40 次操作，刷新后撤销历史清空。',
'- 每个系统的现场和命名快照都留在当前浏览器。换浏览器、移动目录或清理浏览器数据前请导出。导入快照会追加记录，恢复时只影响相应系统。',
'- 「场景自检」对全新状态运行规则，判断默认能否完成、故障能否阻断。网页通过不能验证渲染、联网、世界生成、实际区块加载或其他模组兼容性。',
'- [飞行计算器](index.html#lab/trajectory) 使用本机 Java 原始计算器生成的八组标准轨迹。其他调试台根据列出的源码和文档在网页中推演关键条件与账目。网页不读写正式存档，也不向服务器发指令。',
'- [工作流接线检查](index.html#lab/graph) 可粘贴或选择游戏导出的模板文件。会按本机 '+Object.keys(CATALOG.nodes).length+' 种节点检查连线。示例航线是占位名，设备仍要在目标存档中绑定。模板 JSON 与实验快照是两种文件。','',
'## 分系统目录','']
for(const [i,g] of groups.entries()){
 const row=labs.filter(d=>d.group===g)
 list.push('### '+(i+1)+'　'+g+'（'+row.length+'）','','| 独立调试台 | 玩法与观测目标 | 典型故障 |','|---|---|---|')
 for(const d of row)list.push('| ['+d.title+'](index.html#lab/'+d.id+') | '+d.intro+' | '+d.presets.map(p=>p[0]).join('、')+' |')
 list.push('')
}
fs.writeFileSync('关键玩法与调试目录.md',list.join('\n'))
console.log(groups.map(g=>g+' '+labs.filter(d=>d.group===g).length).join(' / '))
