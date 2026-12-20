(()=>{
const group='发射与飞行', doc='docs/',hv='common/src/main/java/cn/minerealms/ImmersiveAstra/hv/',forge=hv.replace('common','forge'),ground=forge+'gt/HvGroundMachine.java',wiki=doc+'wiki/README.md',ok=()=>'',E=(n,max=5000000)=>['储能',n,0,max,1,'EU'],qty=(t,n,unit='件',max=1000000)=>[t,n,0,max,1,unit]
function add(id,title,intro,source,fields,presets,stats,steps,note,actions=[],extra={}){lab({id,title,intro,group,source,fields,presets,stats,steps,note,actions,...extra})}
const recipes={
 'LV 密封圈':[30,240,4,{'橡胶板':3,'钢环':1},4],
 'MV 密封圈':[120,100,4,{'橡胶板':2,'钢环':1},5],
 'MV 储箱板':[120,160,2,{'铝板':2,'钢板':1},18],
 'EV 承压层压板':[1920,320,4,{'储箱板':2,'钛板':4,'聚四氟乙烯板':2}],
 'IV 真空隔热挡板':[7680,600,4,{'层压板':4,'钨钢板':4,'铱板':2,'聚苯并咪唑 mB':288}],
 'LuV 低温分流总成':[30720,1000,2,{'隔热挡板':2,'LuV 泵':2,'铌钛板':4,'聚苯并咪唑 mB':576}],
 'ZPM 直线牵引驱动':[122880,1400,2,{'低温分流总成':2,'ZPM 电动机':2,'ZPM 传感器':2,'硅岩合金板':4,'ZPM 电路':2,'焊料 mB':576,'润滑油 mB':2000}]}
const r=s=>recipes[s.item],cost=s=>r(s)[0]*r(s)[1]*s.n
add('materials','航天材料与制造','按批次核算原料、耗电和工时，找出产线瓶颈。',[doc+'39-lv-uhv-manufacturing.md',doc+'27-hv-first-flight.md'],
{item:['生产目标','EV 承压层压板',Object.keys(recipes)],n:['生产批次',2,1,50,1,'批'],power:qty('可供功率',1920,'EU/t'),eu:E(1500000,10000000000),stock:qty('齐套原料',2,'批'),space:qty('输出余量',8),out:qty('成品',0)},
[['电压不足',{power:480}],['少一批料',{stock:1}],['堵仓',{space:6}]],s=>[['能耗',cost(s)+' EU'],['用时',r(s)[1]*s.n+' 刻'],['本批产量',r(s)[2]*s.n+' 件'],['供电要求',r(s)[0]+' EU/t']],
[['核对产线',s=>s.power<r(s)[0]?'至少提供 '+r(s)[0]+' EU/t':'',s=>r(s)[4]?'编程电路 '+r(s)[4]+' 号':'核对机器和材料清单'],
['备料',s=>s.stock<s.n?'还缺 '+(s.n-s.stock)+' 批完整原料':'',s=>Object.entries(r(s)[3]).map(([k,n])=>k+' × '+n*s.n).join('、')],
['生产入库',s=>s.power<r(s)[0]?'提高功率':s.stock<s.n?'补齐原料':s.eu<cost(s)?'补电 '+(cost(s)-s.eu)+' EU':s.space<s.n*r(s)[2]?'腾出 '+(s.n*r(s)[2]-s.space)+' 个位置':'',s=>{s.stock-=s.n;s.eu-=cost(s);s.out+=s.n*r(s)[2];s.space-=s.n*r(s)[2];return '本次入库 '+s.n*r(s)[2]+' 件'}]],
'按基础配方一次结算，忽略超频和联动替代配方。齐套原料按批计算。',[],{detail:s=>Object.entries(r(s)[3]).map(([k,n])=>k+' × '+n*s.n).join('　')})
add('stand','发动机试车架','分开验证压力试验、静态点火与地面认证。',[ground,doc+'27-hv-first-flight.md'],
{ready:['结构成型',true],article:qty('地面试验件',1),eu:E(100000),fuel:qty('燃料',200,'mB'),lox:qty('液氧',400,'mB'),clear:['输出仓有空位',true],ticks:qty('已运行',0,'刻',400),proof:['地面认证',false]},
[['静态点火断氧',{lox:399}],['证书堵仓',{clear:false}],['压力试验断电',{eu:40000}]],s=>[['余电',s.eu+' EU'],['可点火',Math.min(200,s.fuel,Math.floor(s.lox/2),Math.floor(s.eu/250))+' 刻'],['进度',s.ticks+' / 400'],['凭证',s.proof?'已签发':'未签发']],
[['装入试验件',s=>!s.ready?'先成型试车架':!s.article?'补一件地面试验件':'',s=>{s.article--;s.ticks=0;return '试验件已装入'}],
['压力试验',s=>s.eu<50000?'需 50,000 EU，压力阶段不消耗流体':'',s=>{s.eu-=50000;s.ticks=200;return '200 刻 × 250 EU'}],
['静态点火',s=>s.eu<50000?'补足 50,000 EU':s.fuel<200?'补足 200 mB 燃料':s.lox<400?'补足 400 mB 液氧':'',s=>{s.eu-=50000;s.fuel-=200;s.lox-=400;s.ticks=400;return '点火 200 刻完成'}],
['签发认证',s=>!s.clear?'腾空输出总线后继续':'',s=>{s.proof=true;return '本人取得 P-01 地面认证'}]],'资源按整段结算。游戏中按刻消耗，缺料时暂停。')
const craft=['P01','L10','C20','H40','S50'],names=['P-01','L-10','C-20','H-40','S-50'],cfg=s=>FLIGHTS[craft[names.indexOf(s.v)]]||{fuel:10000,lox:16000,eu:2000000},test=s=>names.indexOf(s.v)
add('pad','发射台与火箭加注','切换五种火箭，检查型号、任务资格、推进剂和发射净空。',[wiki,hv+'HvVehicle.java',forge+'HvProgramData.java',doc+'50-launch-production-readiness.md'],
{v:['运载器','C-20',names],pad:['发射台','LP-2',names.map((x,i)=>'LP-'+i)],kit:['套件匹配且结构成型',true],permit:['本人认证进度','轨道研究',['无','地面试验','制导数据','轨道研究']],cargo:['已签收并回收 C-20 货运',false],fuel:qty('燃料',60000,'mB'),lox:qty('液氧',108000,'mB'),eu:E(8000000,50000000),sky:['发射轴与登船桥净空',true],active:qty('在飞任务',0,'艘',16)},
[['加注差 1 mB',{lox:107999}],['H-40 缺货运履历',{v:'H-40',pad:'LP-3'}],['发射轴被挡',{sky:false}]],s=>[['燃料需求',cfg(s).fuel+' mB'],['液氧需求',cfg(s).lox+' mB'],['电池装载',cfg(s).eu+' EU'],['适配','LP-'+test(s)]],
[['装配',s=>!s.kit?'修复结构并换上对应套件':s.pad!=='LP-'+test(s)?'换到 LP-'+test(s):'',s=>s.v+' 装配就绪'],
['查任务账本',s=>test(s)===4?'':(['无','地面试验','制导数据','轨道研究'].indexOf(s.permit)<Math.min(3,test(s)+1)?'本人缺少'+['地面试验','制导数据','轨道研究','轨道研究'][test(s)]:test(s)===3&&!s.cargo?'先用 C-20 完成签收、着陆与回收':''),s=>test(s)===4?'LP-4 独立任务条件在超重货运台检查':'个人资格通过'],
['加注充电',s=>s.fuel<cfg(s).fuel?'缺燃料 '+(cfg(s).fuel-s.fuel)+' mB':s.lox<cfg(s).lox?'缺液氧 '+(cfg(s).lox-s.lox)+' mB':s.eu<cfg(s).eu?'缺电 '+(cfg(s).eu-s.eu)+' EU':'',s=>{const a=cfg(s);s.eu-=a.eu;s.fuel-=a.fuel;s.lox-=a.lox;return '标准装载完毕'}],
['发射放行',s=>!s.sky?'清空上空和登船桥':test(s)<4&&s.active>=16?'在飞任务已达 16，等待释放':'',s=>{if(test(s)<4)s.active++;return s.v+' 完成地面检查'}]],
'仅核算标准装载。套件、组装能耗、货单和航路各自另计。S-50 只核对型号与装载量。',[['适配并补足',ok,s=>{const a=cfg(s);s.pad='LP-'+test(s);s.fuel=a.fuel;s.lox=a.lox;s.eu=a.eu;return '已匹配发射台及三项标准用量'}]])
const profiles={'P-01 探空':'P01','L-10 轨道':'L10','C-20 无人':'C20','H-40 标准':'H40','L-10 神秘 EV':'THAUMIC_EV_V1','L-10 星辉 EV':'STARLIGHT_EV_V1','L-10 神秘 IV':'THAUMIC_IV_V1','L-10 星辉 IV':'STARLIGHT_IV_V1'}
const trace=s=>FLIGHTS[profiles[s.profile]],row=s=>{const a=trace(s).data;return a.find(x=>x[0]>=s.time)||a.at(-1)}
add('trajectory','飞行计算器','拖动时间观察飞行阶段，用八组物理轨迹复查分离、入轨与回收。',[hv+'HvFlightComputer.java',hv+'HvPropulsion.java',hv+'HvVehicle.java'],
{profile:['飞行方案','C-20 无人',Object.keys(profiles)],time:['回放时刻',0,0,2300,0.01,'s'],clear:['发射轴畅通',true],output:['回收仓可接收',true]},
[['回收仓满',{output:false}],['发射中止',{clear:false}]],s=>[['物理高度',(row(s)[2]/1000).toFixed(2)+' km'],['合速度',row(s)[3]+' m/s'],['推进剂',row(s)[5]+' kg'],['耗电',row(s)[6]+' EU']],
[['点火',s=>s.clear?'':'移除遮挡后重新点火',s=>{s.time=trace(s).data.find(x=>x[1]==='ASCENT1')[0];return '一级上升'}],
['越过大气层',ok,s=>{s.time=trace(s).data.find(x=>x[2]>=100000)[0];return '物理高度超过 100 km'}],
['检查轨道',ok,s=>{const t=trace(s);s.time=(t.data.find(x=>x[1]==='ORBIT')||t.data.reduce((a,b)=>a[2]>b[2]?a:b))[0];return t.orbit?'稳定入轨':'P-01 为探空任务，达到弹道顶点'}],
['再入',ok,s=>{s.time=trace(s).data.find(x=>x[1]==='REENTRY')[0];return '再入大气层'}],
['着陆',ok,s=>{s.time=trace(s).data.at(-1)[0];return '返回舱已落地，等待回收'}],
['回收',s=>row(s)[1]!=='LANDED'?'拖到着陆时刻再回收':!s.output?'清空回收仓，返回舱会等待':'',s=>'本次回收成功，峰值 '+(trace(s).peak/1000).toFixed(2)+' km']],
'Java 原始计算器按 0.05 秒积分，每 2 秒和换段时采样。各型使用默认载荷，C-20 与 H-40 在轨停留 60 秒后指令返航。收货与障碍为网页条件。',[],{trace})
})();
