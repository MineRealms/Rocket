(()=>{
const q=(k,n=1,m=1000000,u='')=>[k,n,0,m,1,u],b=(k,x=true)=>[k,x],c=(k,...a)=>[k,a[0],a],ok=()=>'',doc='docs/',fj='forge/src/main/java/cn/minerealms/ImmersiveAstra/',hv=fj+'hv/',ground=hv+'gt/HvGroundMachine.java',wiki=doc+'wiki/README.md'
let group='发射与飞行'
function make(id,title,intro,source,fields,presets,stats,steps,note,actions=[],extra={}){lab({id,title,intro,source,fields,presets,stats,steps,note,actions,group,...extra})}
group='轨道工程'
const cs='common/src/main/java/cn/minerealms/ImmersiveAstra/',env=fj+'environment/settlement/'
const vol=s=>s.x*s.y*s.z,draw=s=>s.count*(s.length==='甲板灯'?Number(s.level>0):Number(s.length)*s.level)
make('orbit-light','舱内照明与调光','调整选区和灯具长度，预览灯色、亮度和每刻耗电。',[doc+'40-modular-orbital-station.md',fj+'station/lighting/LightSelection.java'],
{x:['宽',16,1,48,1,'格'],y:['高',8,1,48,1,'格'],z:['深',16,1,48,1,'格'],allowed:b('灯段均已加载、有支撑且获授权'),length:c('每盏格数','4','3','2','1','甲板灯'),count:['灯具数量',4,1,256,1,'盏'],level:q('亮度档',3,4),red:q('红',156,255),green:q('绿',230,255),blue:q('蓝',255,255),power:q('连续供电',64,65536,'EU/t'),applied:b('已写入整盏灯',false)},
[['选区超容',{x:32,y:9,z:32}],['断电',{power:0}],['灯段缺支撑',{allowed:false}]],s=>[['选区',vol(s)+' 格'],['方块光照',[0,5,9,12,15][s.level]],['本组耗电',draw(s)+' EU/t'],['彩光名额',s.level?Math.min(6,s.count):0]],
[['框选',s=>Math.max(s.x,s.y,s.z)>32?'单边最多 32 格':vol(s)>8192?'选区最多 8,192 格':'',s=>'选区尺寸合格'],['写入调光',s=>!s.allowed?'检查每段支撑、区块和操作权限':'',s=>{s.applied=true;return '选中任一段后整盏灯一起调整'}],['连续供电',s=>s.power<draw(s)?'每刻还差 '+(draw(s)-s.power)+' EU，缓冲耗完将熄灭':'',s=>s.level?'可稳定亮灯':'灯具已调至关闭']],
'以全部合格、同型的灯具为例。色带表示所选颜色与档位，仅估算稳态负载。RocketFlow 附近最多六盏灯参与补光。')
const sides=['north','south','east','west'],opts=['通畅宜居','缺少支撑','头部受阻','脚部失压','有碰撞体']
const count=s=>sides.filter(k=>s[k]===opts[0]).length
make('orbit-respawn','空间站重生锚','逐侧检查脚下承托、两格净空和气压，模拟绑定后站体发生变化。',[env+'StationRespawnAnchor.java',env+'HabitatBerth.java',fj+'station/StationModules.java'],
{ready:b('空间站就绪'),allowed:b('拥有访问权'),ev:b('EV 工坊有效'),north:c('北侧',...opts),south:c('南侧',...opts),east:c('东侧',...opts),west:c('西侧',...opts),bound:b('已绑定锚点',false),after:b('重生时工坊与甲板仍在')},
[['无安全落脚点',{north:opts[1],south:opts[2],east:opts[3],west:opts[4]}],['绑定后拆工坊',{bound:true,after:false},2],['工坊未升级',{ev:false}]],
s=>[['可用落点',count(s)+' / 4'],['锚点',s.bound?'已绑定':'未绑定'],['重生复检',s.after&&s.ready&&count(s)?'可用':'受阻']],
[['验证权限',s=>!s.allowed||!s.ready||!s.ev?'需要就绪的站体、访问权以及有效 EV 工坊':'',s=>'符合绑定条件'],['绑定锚点',s=>!count(s)?'至少清理一侧，两格净空且宜居，脚下要有承托':'',s=>{s.bound=true;return '已设为重生点'}],['重生复检',s=>!s.bound?'先绑定锚点':!s.ready||!s.after||!s.ev?'恢复 EV 工坊、甲板和就绪状态':!count(s)?'落点已失效，检查四周空间和压力':'',s=>'本锚点有安全重生位置']],
'用四邻状态代替碰撞箱和气密求解，假设已加载、位于世界边界内。只检查本站锚点，不改变游戏重生设置。')
group='运输与自动化'
const bill=s=>s.ticks*s.eut
make('live-workshop','飞船内的 GT 产线','圈选完整机器，断开岸电，测试随船生产、无人停机与复位。',[doc+'live-vessels.md',cs+'belt/vessel/VesselMachines.java'],
{whole:b('机器、仓口和检查空间均在船内'),cut:b('断开岸电及外接管网'),owned:b('设备授权且支持移动'),valid:b('随船重组后结构有效'),loaded:b('有人值守或近距离加载'),eut:q('自定义工序功率',480,100000,'EU/t'),ticks:q('工序时长',200,12000,'刻'),eu:q('机器电量',96000,2000000000,'EU'),drive:q('独立推进储能',500000,2000000000,'EU'),hold:b('船舱无人且已停稳对齐'),free:b('原位置可复位')},
[['结构被截断',{whole:false}],['只有推进电量',{eu:0}],['无人卸载',{loaded:false}],['复位受阻',{free:false}]],
s=>[['工序用电',bill(s).toLocaleString('zh-CN')+' EU'],['供电缺口',Math.max(0,bill(s)-s.eu)+' EU'],['推进储能',s.drive+' EU']],
[['圈选装配',s=>!s.whole?'不要截断多方块或双箱':!s.cut?'断开岸电、管网与支架':!s.owned?'检查设备所有者和移动支持':'',s=>'选区检查通过'],['重建舱内设备',s=>!s.valid?'复查内部仓口和结构':'',s=>'舱内电网已接入'],['随船生产',s=>!s.loaded?'远离且无人，设备随区块卸载暂停':!bill(s)?'输入非零的工序时长和功率':s.eu<bill(s)?'给机器单独充电，推进储备无法代付':'',s=>{s.eu-=bill(s);return '已完成一批，推进储能未动'}],['对齐复位',s=>!s.hold||!s.free?'停稳对齐、清舱并腾空复位位置':'',s=>'允许复位并重新检查结构']],
'针对磁石试验船。默认具备驾驶权和原料，按自填功率及刻数结算一批机器耗电。未运行 GT 方块实体或移动碰撞。')
})();
