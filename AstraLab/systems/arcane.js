(()=>{
const q=(k,n=1,m=1000000,u='')=>[k,n,0,m,1,u],b=(k,x=true)=>[k,x],c=(k,...a)=>[k,a[0],a],ok=()=>'',doc='docs/',fj='forge/src/main/java/cn/minerealms/ImmersiveAstra/',hv=fj+'hv/',ground=hv+'gt/HvGroundMachine.java',wiki=doc+'wiki/README.md'
let group='发射与飞行'
function make(id,title,intro,source,fields,presets,stats,steps,note,actions=[],extra={}){lab({id,title,intro,source,fields,presets,stats,steps,note,actions,group,...extra})}
group='魔法与折跃'
const root=fj+'orbitalmagic/',magic=root+'OrbitalMagic.java',common=()=>({ready:b('联动可用且本人母站已就绪'),range:q('距锚点',16,128,'格'),eu:q('站内电量',1500000,100000000,'EU')}),check=s=>!s.ready?'确认联动、站主、服役、空闲与气源':s.range>32?'移至锚点 32 格范围内':s.eu<100000?'保留 100,000 EU 站务用电':'',n=s=>Math.ceil((20-s.x)/(s.light<=5?2:1))
make('observation','星辉光谱观测','调整日照可见比例，比较暗区和亮区完成曝光的用时与成本。',[magic,root+'astral/OrbitalObservation.java'],
{...common(),focus:b('聚焦器与目标一致'),clear:b('观测孔畅通'),light:q('日照可见',5,100,'%'),liquid:q('星辉液',500,4000,'mB'),x:q('累计曝光',0,20,'点')},
[['光照刚过临界',{light:6}],['观测孔被挡',{clear:false}],['站务余电不足',{eu:181919}]],s=>[['剩余曝光',n(s)+' 秒'],['还需星辉液',50*n(s)+' mB'],['还需电量',8192*n(s)+' EU']],
[['校验母站',check,s=>'可访问观测台'],['对准',s=>!s.clear||!s.focus?'匹配聚焦器并清空观测孔':'',s=>'每秒增加 '+(s.light<=5?2:1)+' 点曝光'],['完成曝光',s=>check(s)||(!s.focus||!s.clear?'恢复观测通路':s.liquid<50*n(s)?'补足星辉液或在可见度 ≤5% 时重试':s.eu<100000+8192*n(s)?'电量须另外保留 100,000 EU':''),s=>{const t=n(s);s.eu-=8192*t;s.liquid-=50*t;s.x=20;return '历时 '+t+' 秒，取得光谱'}]],'按 Forge 的光谱采样代码，假设光照恒定。设备每 20 刻取样一次，目标为 20 点。')
make('thaum','炼金炉热调节','检查密封区内的炉体绑定，比较取得裂隙回响前后的批次耗电。',[magic,root+'thaum/Thermoregulator.java',root+'thaum/OrbitalThaum.java'],
{...common(),research:b('已解锁熔炉研究'),seal:b('玩家和两台设备在密封区'),adj:q('可绑定相邻熔炉',1,6,'台'),echo:b('已带回裂隙回响',false),runs:q('调节批次',10,200,'批')},
[['两炉冲突',{adj:2}],['调节器失压',{seal:false}]],s=>[['每批耗电',cost(s)+' EU'],['总消耗',cost(s)*s.runs+' EU'],['绑定',s.adj===1?'唯一':'待检查']],
[['站务检查',check,s=>'站点在线'],['绑定熔炉',s=>!s.research?'先完成对应研究':!s.seal?'检查气密条件':s.adj!==1?'只保留一台可绑定相邻熔炉':'',s=>'绑定完成'],['调节',s=>!s.runs?'至少调节一批':s.eu<100000+s.runs*cost(s)?'额外保留 100,000 EU':'',s=>{s.eu-=cost(s)*s.runs;return '已结算 '+s.runs+' 批'}]],'仅模拟神秘时代联动的绑定与电量。批次输入代表成功触发调节的次数。')
function cost(s){return s.echo?384:512}
make('rift','轨道裂隙门','输入研究记录和入门时间，比较光谱加持下的开放窗口。',[magic,root+'rift/OrbitalRift.java',root+'rift/RiftData.java'],
{...common(),research:b('有熔炉记录与两项神秘研究'),spectrum:b('本母站光谱记录',false),reagent:q('裂隙试剂'),safe:b('防护及落脚点安全'),wait:q('开启后经过',500,2400,'刻'),inside:b('已进入裂隙',false)},
[['窗口刚过期',{wait:600}],['只够仪式用电',{eu:1250000}]],s=>[['开启时长',s.spectrum?'60 秒':'30 秒'],['净余时间',Math.max(0,(s.spectrum?1200:600)-s.wait)+' 刻'],['区域',s.inside?'裂隙':'母站']],
[['研究准入',s=>check(s)||(!s.research?'核验炉体记录及 ENTEROUTER、PRIMPEARL 研究':!s.safe?'准备防护与落脚点':''),s=>'准入通过'],['启动仪式',s=>!s.reagent?'需要裂隙试剂':s.eu<1350000?'仪式和站务预留合计 1,350,000 EU':'',s=>{s.reagent--;s.eu-=1250000;return '门已开启，试剂及电量已扣'}],['进门',s=>s.wait>=(s.spectrum?1200:600)?'窗口已关闭，重新开门或缩短等待':!s.safe?'缺乏安全落脚点':'',s=>{s.inside=true;return '进入个人裂隙场地'}]],'假定维度可用、场地有名额、同一入口，未模拟异世界生成。',[['返回母站',s=>s.inside?'':'尚未进入',s=>{s.inside=false;return '已经返程'}]])
make('alfheim','亚尔夫海姆折跃艇','核对两次 IV 入轨记录，检查去程与回程的充能和落点。',[doc+'alfheim-gate.md',hv+'AlfheimTravel.java'],
{mods:b('四项魔法联动与维度可用'),a:b('神秘 IV 本人回收'),z:b('星辉 IV 本人回收'),bound:b('艇主在座并持航标'),charge:q('充能匣',2,2,'枚'),land:b('出发侧有安全返航点'),away:b('位于亚尔夫海姆',false)},
[['只带单程充能',{charge:1}],['只有 EV 记录',{a:false}],['返航受阻',{land:false}]],s=>[['剩余穿越',s.charge+' 次'],['地点',s.away?'亚尔夫海姆':'主世界'],['双系许可',s.a&&s.z?'有效':'未取得']],
[['检查许可',s=>!s.mods?'检查神秘时代、星辉、植物魔法、Pollution 和维度':!s.a||!s.z?'本人须分别回收两种 IV 型 L-10':'',s=>'驾驶许可有效'],['穿门',s=>!s.bound?'登艇并手持航标':!s.charge?'至少装入一枚充能匣':s.away?'已抵达':'',s=>{s.away=true;s.charge--;return '抵达亚尔夫海姆'}],['返航',s=>!s.away||!s.bound?'先进入异界并登艇':!s.charge?'补充一枚充能匣':!s.land?'原点及备用落点均不安全，保留充能':'',s=>{s.charge--;s.away=false;return '艇主与艇一同返回'}]],
'使用完整联动的往返检查。默认去程落点安全，手动选择返航落点是否可用。')
})();
