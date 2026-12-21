(()=>{
const q=(k,n=1,m=1000000,u='')=>[k,n,0,m,1,u],b=(k,x=true)=>[k,x],c=(k,...a)=>[k,a[0],a],ok=()=>'',doc='docs/',fj='forge/src/main/java/cn/minerealms/ImmersiveAstra/',hv=fj+'hv/',ground=hv+'gt/HvGroundMachine.java',wiki=doc+'wiki/README.md'
let group='发射与飞行'
function make(id,title,intro,source,fields,presets,stats,steps,note,actions=[],extra={}){lab({id,title,intro,source,fields,presets,stats,steps,note,actions,group,...extra})}
const y=s=>s.base+29.05+s.h*(Math.max(s.bound,s.base+129.05)-s.base-29.05)/100000
make('handoff','跨维度交接','对照 L-10 的物理高度与场景 Y，排查预加载和交接失败。',[hv+'HvRocketEntity.java',fj+'Config.java',doc+'27-hv-first-flight.md'],
{base:q('箭脚起点 Y',70,320),bound:['场景交接 Y',8000,384,16384,1,'格'],h:q('物理高度',100000,450000,'m'),dest:b('目标维度存在'),loaded:q('已就绪区块',9,9,'/ 9'),wait:q('预载已用时间',20,2000,'刻'),world:c('当前维度','地表','轨道'),target:q('轨道入口 Y',600,8192,'格')},
[['场景 Y 约 512',{h:5227}],['区块超时',{h:96000,loaded:8,wait:601}],['目标缺失',{dest:false}]],
s=>[['地表投影 Y',y(s).toFixed(1)],['物理高度',(s.h/1000).toFixed(2)+' km'],['距交接',Math.max(0,100000-s.h)+' m'],['轨道侧 Y',s.h>=100000?(s.target+(s.h-100000)*.005).toFixed(1):'未越界']],
[['准备新区块',s=>s.world!=='地表'?'当前已在轨道':s.h<=15000?'上升超过 15 km 后才开始预载':!s.dest?'目标维度缺失，核对维度提供方':'',s=>'地表上升段，已请求目标区块'],
['检查预载',s=>s.h>95000&&s.loaded<9?s.wait>600?'预载超过 600 刻，交接超时':'目标区块未齐，暂停推进':'',s=>'区块检查通过'],
['交接轨道',s=>s.h<100000?'交接需要物理高度达到 100 km':s.loaded<9||!s.dest?'补齐目标维度和区块':'',s=>{s.world='轨道';return '交接到轨道侧 Y '+(s.target+(s.h-100000)*.005).toFixed(1)}]],
'固定 L-10 上升段。Y 是场景坐标，步行或创造飞行越过 Y=512 不触发本流程。就绪数代替异步区块任务。',[
['升至交接高度',ok,s=>{s.h=100000;return '已设为 100 km'}],['重试预载',ok,s=>{s.loaded=9;s.wait=0;return '9 区块已就绪'}]])
make('guidance','飞行数据与制导','从返回舱取回数据，确认信物可用后送入遥测台。',[ground,hv+'HvProgramData.java',wiki],
{v:c('任务','P-01 探空','L-10 入轨'),valid:b('有效飞行凭证'),old:b('凭证已使用',false),space:b('输出总线有空位'),power:q('电量',96000,1000000,'EU'),ticks:q('分析进度',0,200,'刻')},
[['复制的凭证',{old:true}],['断电',{power:95000}],['仓满',{space:false}]],s=>[['可运行',Math.min(200-s.ticks,Math.floor(s.power/480))+' 刻'],['分析进度',s.ticks/2+'%'],['目标',s.v.startsWith('P')?'制导数据':'轨道数据']],
[['核验回收记录',s=>!s.valid?'核对真实任务记录':s.old?'凭证已核销，换一份未分析的数据':'',s=>'遥测台已受理'],
['分析',s=>s.power<(200-s.ticks)*480?'还缺 '+((200-s.ticks)*480-s.power)+' EU':'',s=>{s.power-=(200-s.ticks)*480;s.ticks=200;return '已完成 200 刻分析'}],
['签发结果',s=>!s.space?'清空输出总线':s.old||!s.valid?'换用有效未核销凭证':'',s=>{s.old=true;return s.v.startsWith('P')?'制导数据已入库，可推进 L-10':'轨道数据已入库，可推进 C-20'}]],'用开关模拟世界账本校验。每刻消耗 480 EU，按剩余进度一次结清。')
make('crew','真空试验与载人资格','给同一名驾驶员完成真空试验和 C-20 载人认证。',[ground,hv+'HvProgramData.java',doc+'36-research-logistics-and-eva-power.md'],
{orbit:b('已完成轨道研究'),support:q('生命保障装置'),seal:q('密封件',4),gas:q('气态氧',1200,50000,'mB'),power:q('试车与分析用电',384000,2000000,'EU'),record:c('本人已回收记录','C-20 无人试飞','C-20 建站','C-20 货运','他人试飞'),vac:b('真空合格',false),cert:b('持有载人资格',false)},
[['用货运代替试飞',{record:'C-20 货运'}],['气态氧不足',{gas:1199}]],s=>[['试验供氧',Math.min(600,Math.floor(s.gas/2))+' 刻'],['真空试验',s.vac?'合格':'待试验'],['载人资格',s.cert?'已签发':'缺少']],
[['准备试验',s=>!s.orbit?'需要本人轨道研究':!s.support||s.seal<4?'需要 1 套生命保障和 4 个密封件':'',s=>{s.support--;s.seal-=4;return '试验材料已装入'}],
['真空试验',s=>s.gas<1200?'气态氧需 1,200 mB，核对流体类型':s.power<288000?'试验需 288,000 EU':'',s=>{s.power-=288000;s.gas-=1200;s.vac=true;return '持续 600 刻，已签发真空证书'}],
['载人认证',s=>!s.vac?'需真空合格':s.record!=='C-20 无人试飞'?'本人须完成 C-20 无人试飞并回收':s.power<96000?'分析需 96,000 EU':'',s=>{s.power-=96000;s.cert=true;return '完成遥测台认证，另需目标站权限'}]],'主世界、结构成型、输出可用。两台设备合并显示电量，并按阶段结算。')
make('relay','L-10 导航中继','模拟卫星的回传周期、到期停发和回原台维护。',[wiki,'common/src/main/java/cn/minerealms/ImmersiveAstra/hv/L10RelayLedger.java'],
{owner:b('本人原 LP-1'),compass:q('追溯指南针'),orbit:b('已稳定入轨'),age:q('距上次维护',72000,500000,'刻'),distance:q('离原控制器',6,256,'格'),red:q('红石'),count:q('历次累计信号',0,1000000,'条')},
[['无载荷',{compass:0}],['距离过远',{distance:9}],['还在服务',{age:71999}]],s=>[['本周期信号',Math.floor(Math.min(72000,s.age)/1200)+' 条'],['中继半径','1,024 格'],['状态',s.age<72000?'回传中':'待维护']],
[['装载',s=>!s.owner||!s.compass?'由机主装入追溯指南针':'',s=>{s.compass--;return '增加载荷 120 kg'}],['部署中继',s=>!s.orbit?'等待 L-10 稳定入轨':'',s=>'读取指定时刻的中继记录'],['维护',s=>s.age<72000?'满 72,000 刻后才需维护':s.distance>8||!s.owner?'回到本人原 LP-1 八格内':!s.red?'准备红石':'',s=>{s.red--;s.count+=60;s.age=0;return '信号累计 '+s.count+' 条，维护周期重置'}]],'按预设时刻读取已部署的中继。每 1,200 刻一条信号。',[['快进一分钟',ok,s=>{s.age=Math.min(500000,s.age+1200);return '已增加 1,200 刻'}]])
make('sample','月样溯源与分析','验证登陆任务、样罐归属和样本的一次性分析。',[doc+'36-research-logistics-and-eva-power.md',fj+'lunar/LunarResearchData.java',ground],
{land:b('着陆且已消耗推进剂'),free:b('背包有空位'),issued:b('本次已取样',false),match:b('本人及任务凭证吻合'),spent:b('样品已分析',false),eu:q('遥测台电量',96000,500000,'EU'),out:b('输出仓可用')},
[['重复取样',{issued:true}],['凭证不符',{match:false}],['样品已核销',{issued:true,spent:true},1]],s=>[['采样',s.issued?'已签发':'待签发'],['分析用电','96,000 EU'],['凭证',s.spent?'已核销':'未使用']],
[['月面取样',s=>!s.land?'需落地的有效任务':s.issued?'本次飞行已发过样品':!s.free?'空出一个背包格':'',s=>{s.issued=true;return '采样成功，保留飞行与玩家凭证'}],['回地核验',s=>!s.issued||!s.match?'核对世界、站点、任务、样本和本人':s.spent?'此样本已分析':'',s=>'已放入分析仓'],['分析',s=>s.eu<96000?'需 96,000 EU':!s.out?'先清空输出仓':'',s=>{s.eu-=96000;s.spent=true;return '产出月球研究数据'}]],'跳过飞行航程。身份与凭证使用开关，分析按整批结算。')
make('eva','舱外服续航','把出舱、作业和返程放在同一张氧气与电量预算里。',[fj+'equipment/EvaSuitPower.java',doc+'35-equipment-models-and-eva.md',doc+'36-research-logistics-and-eva-power.md'],
{worn:b('穿戴舱外服'),power:q('剩余电量',460800,1600000,'EU'),air:q('氧气与吸收剂',1200,1800,'秒'),job:q('舱外作业',600,1800,'秒'),back:q('返程耗时',120,1800,'秒'),kit:q('补给芯'),reserve:q('供电站余电',1200000,5000000,'EU')},
[['去得了回不来',{power:320000}],['满电缺氧',{power:1600000,air:200}]],s=>[['有效续航',Math.min(s.air,Math.floor(s.power/512))+' 秒'],['电量上限','160 万 EU'],['耗电','512 EU/s']],
[['穿戴检查',s=>!s.worn?'把宇航服穿到胸甲槽':!s.air||s.power<512?'先充电并补给':'',s=>'舱内不消耗真空补给'],...['舱外作业','返回气闸'].map((t,i)=>{const k=i?'back':'job';return [t,s=>!s.worn?'穿戴舱外服':s.air<s[k]?'补给不足，缺 '+(s[k]-s.air)+' 秒':s.power<s[k]*512?'缺电 '+(s[k]*512-s.power)+' EU':'',s=>{s.air-=s[k];s.power-=s[k]*512;return t+'完成'}]})],
'以标准宇航服为例。整段结算，补给和充电用于模拟可用的安全舱服务。',[['更换补给芯',s=>!s.kit?'缺补给芯':s.air===1800?'已满':'',s=>{s.kit--;s.air=1800;return '恢复 1,800 秒耗材'}],['站内充电',s=>!s.reserve?'站内无电':s.power===1600000?'已充满':'',s=>{let n=Math.min(1600000-s.power,s.reserve);s.power+=n;s.reserve-=n;return '补入 '+n+' EU'}]])
})();
