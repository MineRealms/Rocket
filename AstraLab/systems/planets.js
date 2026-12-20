(()=>{
'use strict';
const F='forge/src/main/java/cn/minerealms/ImmersiveAstra/', C='common/src/main/java/cn/minerealms/ImmersiveAstra/';
const add=spec=>lab({group:'行星与勘探',...spec});
const count=(label,n,max=64,unit='')=>[label,n,0,max,1,unit];
const choice=(label,values,def=values[0])=>[label,def,values];
const grades=['EV','IV','LuV','ZPM','UV'];
const geodoc='docs/57-planet-industries.md', process=C+'planetary/shared/PlanetProcess.java';
const weatherdoc='docs/planet-weather.md', envdoc='docs/58-planet-environment.md';
const atmos='forge/src/main/resources/data/immersiveastra/celestial/environments.json';
const drives=['IV 氩','LuV 氙','ZPM 氦三','UV 氪'];
// 发动机序号、整趟工质舱、单程秒数、胸甲要求
const routes={
  火星:[0,2,8],主小行星带:[0,3,10],金星:[1,3,12],水星:[1,4,15],'比邻星 b':[2,8,25],
  谷神星:[1,4,16,'耐寒'],木星高轨:[2,4,18,'耐寒'],木卫一:[2,5,19,'耐热'],木卫二:[2,5,20,'耐寒'],
  木卫三:[2,6,21,'耐寒'],土星环:[3,4,23,'耐寒'],土卫二:[3,5,24,'耐寒'],土卫六:[3,6,25,'耐寒'],
  冥王星:[3,8,30,'耐寒'],'巴纳德 C':[3,12,36,'耐寒']
};
const route=s=>routes[s.to];
function boarding(s){
  const [motor,cells,,gear]=route(s);
  if(!s.home||s.distance>=24) return '回到可停靠的地球母站，与锚点的距离须小于 24 格';
  if(!s.ready) return '带上轨道航图仪，确认舱外服供电和供氧';
  if(s.drive!==drives[motor])return '换用 '+drives[motor]+' 转移级';
  if(s.cells<cells)return '缺少 '+(cells-s.cells)+' 舱配套工质';
  if(s.to==='主小行星带'&&!s.pack)return '前往主带需携带机动背包';
  if(gear&&s.gear!==gear)return '目的地要求'+gear+'胸甲';
}
add({
  id:'planet-expedition',title:'航图远征',intro:'从地球母站选择 15 条航线，检查转移级、工质和防护，测试取消与改道返航。',
  source:['docs/53-planet-expeditions.md',C+'expedition/Expeditions.java',F+'expedition/ExpeditionPlatform.java'],
  note:'按单人生存、步行到母站锚点、携带独立转移级模拟。默认维度可用。忽略穿梭艇替代、区块加载与实际寻路，时间按每秒 20 刻折算。',
  fields:{to:choice('目的地',Object.keys(routes)),drive:choice('转移级',drives),cells:count('配套工质',2,32,'舱'),gear:choice('胸甲防护',['常规','耐热','耐寒']),ready:['航图仪与舱外服就绪',true],pack:['机动背包',false],home:['母站仍可停靠',true],distance:count('距离母站锚点',8,64,'格'),drift:count('倒计时移动',0,20,'格'),safe:['落点畅通',true],away:['已在目的地',false]},
  presets:[['木卫一过热',{to:'木卫一',drive:drives[2],cells:5,gear:'耐寒'},0],['巴纳德少一舱',{to:'巴纳德 C',drive:drives[3],cells:11,gear:'耐寒'},0],['中途走远',{drift:6},1],['主带忘带背包',{to:'主小行星带',cells:3},0]],
  stats:s=>[['所需转移级',drives[route(s)[0]]],['往返工质',route(s)[1]+' 舱'],['出发等待',route(s)[2]+' 秒'],['额外装备',route(s)[3]||(s.to==='主小行星带'?'机动背包':'无')]],
  detail:s=>'地球轨道 → '+s.to+' → '+(s.home?'原母站':'地球出生点附近')+'。'+(s.away?'返航等待 5 秒，工质已在抵达时一次扣除。':'距锚点须小于 24 格，倒计时内相对起点移动须小于 6 格。'+(s.drive===drives[route(s)[0]]?'配套工质'+(s.cells<route(s)[1]?'还缺 '+(route(s)[1]-s.cells)+' 舱。':'足够。'):'请调整转移级。')),
  steps:[
    ['申请远征',s=>s.away?'请先返航':boarding(s),s=>'前往'+s.to+'，倒计时 '+route(s)[2]+' 秒，尚未扣料'],
    ['抵达并结算',s=>s.away?'已经抵达':s.drift>=6?'已取消，返回原位再发起，工质未扣除':boarding(s)||(!s.safe?'清理落点再重试，工质未扣除':''),s=>{s.away=true;s.cells-=route(s)[1];return '抵达'+s.to+'，扣除 '+route(s)[1]+' 舱，保留转移级'}],
    ['返航',s=>!s.away?'需先成功抵达':s.drift>=6?'返航倒计时须留在原位':!s.safe?'清理返航落点':'',s=>{s.away=false;return '等待 5 秒，免费返回'+(s.home?'原母站':'地球出生点附近')}]
  ],
  actions:[['配齐远征装备',s=>s.away?'请先返航':'',s=>{const [m,n,,g]=route(s);s.drive=drives[m];s.cells=Math.max(n,s.cells);s.gear=g||'常规';s.pack=s.to==='主小行星带';s.ready=true;return '已按航线补齐个人装备'}]]
});
// 第二种原料、两块底座、两台设备、耗材、样品、双份条件、档位、特殊投入、流体、加工件和校准件。
const sites={
  '月球':['月海沉积芯层','烧结月壤拱砖','防尘咬合地板','日照退火架','古镜检偏座','分层月壤样筒','撞击玻璃细砂','白昼露天','EV','玻璃板','氦-3','低散射玻璃条','镜面偏振校尺'],
  '火星':['铁染卤层','毛细赤陶砖','防返盐墙裙','阶梯式蒸发盘','井口分盐阀','赤穹卤样瓶','洗净陶砂','高度低于 60','IV','黏土球','水','双孔滤管','井压记录卷'],
  '主小行星带':['蜂窝陨石芯','烧结陨砂砖','耐冲击舱外板','漂移标靶座','岩芯回收滑槽','测距反光片','配重陨砂袋','距原点的 X 或 Z 偏移至少 128 格','IV','铁锭','氩','岩芯回收匣','主带漂移记录'],
  '金星':['酸蚀孔壁','梯度釉砖','耐蚀窗套','喷口集雾钟','旁通洗涤塔段','硫雾样管','失活釉片','高度低于 60','LuV','火星双孔滤管','硫酸','釉封换热片','雾滴分级芯'],
  '水星':['背光冷阱层','反照瓷条砖','遮阳栅面板','可转向集热槽','相变缓冲瓦座','日照试片','退火晶砂','白昼露天','LuV','真空隔热挡板','汞','隔热叠片','热循环校准片'],
  '比邻星 b':['冻露菌床','压纤隔墙','透光纤维格栅','双面驯光架','休眠苗床','暮带花粉纸','冷封孢子囊','光照 4–11','ZPM','发光浆果','氦','柔光菌丝布','双相育苗盒'],
  '谷神星':['含冰裂隙岩','压盐隔热砖','冰库密封墙','低压融盐井','结晶回水盘','盐穹钻屑筒','洗盐晶粒','高度低于 40','LuV','承压壳体层压板','水','抗冻密封条','冷库保温匣'],
  '木星高轨':['层压屏蔽衬板','回收甲板','风道检修格','分层采气绞盘','返舱分压汇流器','采气囊','压差标定片','高度至少 128','ZPM','谷神星抗冻密封条','氢','回收导向环','高压混气筒'],
  '木卫一':['多孔热玄岩','烧蚀玄岩砖','辐热隔缝板','余热虹吸井','熔流分路槽','热泉测签','烧蚀壳粉','高度低于 60','ZPM','低温分流总成','二氧化硫','热震陶芯','耐温探头套'],
  '木卫二':['夹盐冰脉','气孔冰砖','夹层观察窗','定向融冰头座','压平衡采样闸','冰隙深度带','分层冰芯管','高度低于 40','ZPM','谷神星抗冻密封条','水','止回隔膜','密封水样盒'],
  '木卫三':['古沟冰层','沟槽石砌块','磁屏蔽墙板','三向校磁柱','相位接收座','磁偏仪刻盘','定向磁砂','露天且高度至少 90','ZPM','主带岩芯回收匣','氩','交错叠芯','低噪声接收片'],
  '土星环':['疏松冰砾','环冰压块','软捕获网面','冰粒分级轮','捕获网锚座','轨迹示踪片','可换网兜','距原点的 X 或 Z 偏移至少 128 格','UV','木星高轨回收导向环','蒸馏水','洁净冰粒筒','环倾角记录卡'],
  '土卫二':['羽流沉积脊','霜粒复合砖','集霜翅板','脉冲捕雾盘','分时取样轮','时标冰片','盐粒薄片','世界日时每 3000 刻中的前 1000 刻','UV','木卫二止回隔膜','氨','分段捕集芯','羽流样品匣'],
  '土卫六':['烃浸冰岩','冻砂路面','低温围堰板','浮式进液头','分馏换热段','漂浮液位标','烃海混样筒','高度 54–70','UV','木卫一热震陶芯','乙烷','柔性冷封圈','深冷阀芯'],
  '冥王星':['多边冰原','冻胀缓冲砖','折叠防霜门板','低功耗记录座','冬眠样柜','相变霜片','封存存储片','夜间露天','UV','土卫六柔性冷封圈','氮','绝热样袋','远日观测匣'],
  '巴纳德 C':['乳光渗流层','封孔玄釉砖','琥珀观察窗','渗液集取座','相态辨识槽','墨潮取样签','未知液相样瓶','高度低于 60','UV','冥王星绝热样袋','不明液体','辉纹分离片','异相记录匣']
};
const site=()=>choice('采样地点',Object.keys(sites),'火星'), data=s=>sites[s.site];
const events={
  地球:['地磁极光',90,0],月球:['月尘',34,15],水星:['太阳风',65,0,-1],金星:['硫雾',95,12],火星:['沙尘暴',145,23,-1],
  谷神星:['卤冰蒸气',55,9,1],木星高轨:['辐射带',78,0,-1],木卫一:['火山抛射',80,15,1],木卫二:['冰壳震波',50,0,-1],
  木卫三:['磁暴极光',90,0,-1],土星环:['冰屑流',60,0],土卫二:['冰晶羽流',70,9,1],土卫六:['甲烷阵雨',110,12,1],
  冥王星:['氮霜沉积',110,9],'比邻星 b':['恒星耀斑',75,0,-1],'巴纳德 C':['墨潮',85,12]
};
const transmission={地球:.76,火星:.78,金星:.035,'比邻星 b':.68,木卫一:.999,土卫六:.14,冥王星:.95,'巴纳德 C':.45};
const bonus=s=>{
  const effect=events[s.site]?.[3];
  if(s.intensity>=2&&effect===-1)return false;
  if(s.intensity>=2&&effect===1&&s.vent)return true;
  switch(s.site){
    case '月球':case '水星':return s.open&&s.time<=12000;
    case '主小行星带':case '土星环':return s.offset>=128;
    case '比邻星 b':return s.light>=4&&s.light<=11;
    case '谷神星':case '木卫二':return s.y<40;
    case '木星高轨':return s.y>=128;
    case '木卫三':return s.open&&s.y>=90;
    case '土卫二':return s.time%3000<1000;
    case '土卫六':return s.y>=54&&s.y<=70;
    case '冥王星':return s.open&&s.time>=13000&&s.time<23000;
    default:return s.y<60;
  }
};
const baseError=s=>s.layout==='水平相邻'?'':s.layout==='底座颠倒'?data(s)[3]+'下放'+data(s)[1]+'，'+data(s)[4]+'下放'+data(s)[2]:'把两台设备水平相邻摆放';
const sampling=['采集样本',s=>baseError(s)||(s.cd?'等耗材冷却结束':!s.kit?'主手拿'+data(s)[5]:!s.ore?'背包缺少'+data(s)[0]:s.out+1+Number(bonus(s))>128?'腾出样品空间':''),s=>{s.kit--;s.ore--;s.cd=20;const n=bonus(s)?2:1;s.out+=n;return '消耗'+data(s)[5]+'和'+data(s)[0]+'各 1，取得'+data(s)[6]+' × '+n}];
add({
  id:'planet-sampling',title:'双机现场采样',intro:'在 16 个地点试摆两台仪器，调节高度、光照或时间，观察天气如何改变第二份样品。',
  source:[geodoc,C+'planetary/shared/SurveySite.java',C+'planetary/shared/FieldStation.java',C+'environment/weather/PlanetWeather.java'],
  note:'默认人在所选维度且可交互。设备和库存按地点自动对应。天气强度为现场读数，喷口仅影响谷神星、木卫一、土卫二和土卫六。',
  fields:{site:site(),layout:choice('组合方式',['水平相邻','底座颠倒','隔一格','上下叠放']),y:['第一台高度',59,-64,320,1,'格'],offset:count('较大轴偏移量',100,500,'格'),light:count('本地光照',6,15),open:['上方露天',true],time:count('世界日时',6000,23999,'刻'),intensity:count('天气强度',0,3),vent:['附近有活跃喷口',false],kit:count('手持耗材',4),ore:count('背包原料',4),out:count('已采集样品',0,128),cd:count('剩余冷却',0,20,'刻')},
  presets:[['底座颠倒',{layout:'底座颠倒'},0],['采样过快',{cd:18},2],['沙暴中缺料',{intensity:2,ore:0},2],['土卫六喷口缺瓶',{site:'土卫六',y:82,intensity:3,vent:true,kit:0},2]],
  stats:s=>[['当地样品',data(s)[6]],['环境产量',bonus(s)?'2 份':'1 份'],['耗材',data(s)[5]],['原料',data(s)[0]]],
  detail:s=>data(s)[3]+'放在'+data(s)[1]+'上，'+data(s)[4]+'放在'+data(s)[2]+'上。两台上层设备紧邻。双份条件为'+data(s)[7]+'。'+(s.intensity>=2&&events[s.site]?.[3]===-1?'当前天气会取消第二份。':s.intensity>=2&&s.vent&&events[s.site]?.[3]===1?'活跃喷口奖励覆盖地形条件。':''),
  steps:[['确认摆法',baseError,s=>data(s)[3]+'装在'+data(s)[1]+'上，'+data(s)[4]+'装在'+data(s)[2]+'上'],['空手查看',baseError,s=>'基础双份条件为'+data(s)[7]+'，计入天气后可收 '+(bonus(s)?2:1)+' 份'],sampling],
  actions:[['等待一秒',()=>'',s=>{s.cd=0;s.time=(s.time+20)%24000;return '已过 20 刻'}],sampling]
});
const boosted=s=>s.enhance&&['火星','金星'].includes(s.site);
const product=s=>boosted(s)?(s.site==='火星'?3:4):2;
const refine=['精制零件',s=>grades.indexOf(s.grade)<grades.indexOf(data(s)[8])?'至少需要 '+data(s)[8]+' 设备':grades.indexOf(data(s)[8])>=2&&!s.scan?'装配线需要相应研究扫描':s.samples<2?'投入两份'+data(s)[6]:!s.part?'补入'+data(s)[9]:s.fluid<250?'补足 250 mB '+data(s)[10]:boosted(s)&&!s.extra?'缺少'+(s.site==='火星'?'月球镜面偏振校尺':'水星热循环校准片'):s.out+product(s)>128?'清空加工件输出':'',s=>{s.samples-=2;s.fluid-=250;s.part--;if(boosted(s))s.extra--;s.out+=product(s);return '消耗 2 份样品及 1 件'+data(s)[9]+'，获得'+data(s)[11]+' × '+product(s)}];
add({
  id:'planet-refining',title:'跨星精制与校准',intro:'选择一条行星产线，用当地样品与跨星原料制造零件，保留校准件重复生产样品。',
  source:[geodoc,process],note:'按所选地区自动匹配原料。常规板材、石英、电路、电力与配套组装机视为齐备。增产选项只计算火星和金星消耗外星校准件的配方。',
  fields:{site:site(),grade:choice('可用设备最高档位',grades,'IV'),scan:['已扫描前置件',true],samples:count('样品',3,128),part:count('特色投入',1),fluid:count('精制流体',250,8000,'mB'),enhance:['采用外星增产配方',false],extra:count('外星校准件',1),out:count('加工件',0,128),fixture:count('本地校准件',0),kit:count('耗材与矿层配对',4),drill:count('钻井液',250,8000,'mB')},
  presets:[['金星缺滤管',{site:'金星',grade:'LuV',part:0},0],['冥王星未扫描',{site:'冥王星',grade:'UV',scan:false},0],['只剩两份陶砂',{samples:0,out:2},1],['缺少校准件',{fixture:0},2]],
  stats:s=>[['最低档位',data(s)[8]],['特色投入',data(s)[9]],['精制流体',data(s)[10]],['每批产物',data(s)[11]+' × '+product(s)]],
  detail:s=>'精制 '+data(s)[6]+' × 2，加入'+data(s)[9]+'和 250 mB '+data(s)[10]+'。'+(boosted(s)?'另消耗 1 件'+(s.site==='火星'?'月球镜面偏振校尺':'水星热循环校准片')+'。':'')+'保留 1 份样品和 2 件成品制造'+data(s)[12]+'，即可批量采样。',
  steps:[refine,['制造校准件',s=>grades.indexOf(s.grade)<grades.indexOf(data(s)[8])?'升级设备':grades.indexOf(data(s)[8])>=2&&!s.scan?'扫描加工件':s.out<2||s.samples<1?'保留两件加工件和一份当地样品':s.fixture>=64?'腾出校准位':'',s=>{s.out-=2;s.samples--;s.fixture++;return '制成'+data(s)[12]}],
    ['批量采样',s=>!s.fixture?'装入'+data(s)[12]:grades.indexOf(s.grade)<grades.indexOf(data(s)[8])?'组装机档位不足':s.drill<250||s.kit<4?'需要 4 对耗材和原料、250 mB 钻井液':s.samples>124?'腾出 4 份样品空间':'',s=>{s.drill-=250;s.kit-=4;s.samples+=4;return '组装机产出 4 份'+data(s)[6]+'，保留'+data(s)[12]}]],
  actions:[refine]
});
add({
  id:'krypton-line',title:'氪推进装配线',intro:'把木星系零件送上 UV 装配线，核算前往土星环至巴纳德 C 的工质舱批数。',
  source:[geodoc,process],note:'按一名玩家计算，前置扫描、普通机械件与装配线辅料视为齐备。制舱只补足本次航程。',
  fields:{to:choice('目的地',Object.keys(routes).filter(k=>routes[k][0]===3),'巴纳德 C'),helium:['已有氦三级',true],mix:count('高压混气筒',1),cores:count('交错叠芯',2),trucks:count('磁导向滑车',2),drive:['已有氪级',false],gas:count('氪',6000,32000,'mB'),seal:count('谷神星抗冻密封条',6),tanks:count('已装工质舱',0)},
  presets:[['木卫三缺料',{cores:1},0],['差一条密封件',{drive:true,seal:5},1]],
  stats:s=>{const n=Math.ceil(Math.max(0,route(s)[1]-s.tanks)/4);return [['往返',route(s)[1]+' 舱'],['补做',n+' 批'],['需氪',n*2000+' mB'],['需密封条',n*2+' 条']]},
  steps:[['组装转移级',s=>s.drive?'':!s.helium||!s.mix||s.cores<2||s.trucks<2?'需氦三级、混气筒各 1 件，叠芯与滑车各 2 件':'',s=>{if(s.drive)return '复用已有氪级';s.helium=false;s.mix--;s.cores-=2;s.trucks-=2;s.drive=true;return '氪级完工，用时 3200 刻'}],
    ['封装工质',s=>{const n=Math.ceil(Math.max(0,route(s)[1]-s.tanks)/4);return s.gas<n*2000||s.seal<n*2?'再确认 '+n*2000+' mB 氪和 '+n*2+' 条密封件':''},s=>{const n=Math.ceil(Math.max(0,route(s)[1]-s.tanks)/4);s.gas-=2000*n;s.seal-=2*n;s.tanks+=4*n;return '完成 '+n+' 批，净增 '+4*n+' 舱'}],
    ['核对装载',s=>!s.drive||s.tanks<route(s)[1]?'缺少氪级或配套工质舱':'',s=>'备料充足，分配后可余 '+(s.tanks-route(s)[1])+' 舱']]
});

// 大气采集、个人防护与太阳能
const gasTable={火星:[636,'IV',{17:['二氧化碳',.9532],18:['氮',.027],19:['氩',.016],20:['氧',.0013],21:['一氧化碳',.0008]}],金星:[9200000,'LuV',{23:['二氧化碳',.965],24:['氮',.035]}],土卫六:[147000,'UV',{25:['氮',.95],22:['甲烷',.05]}]};
const gas=s=>gasTable[s.site]?.[2][s.circuit];
const amount=s=>gas(s)?Math.floor(Math.min(4000,512000*(gasTable[s.site][0]/101325))*gas(s)[1]):0;
const gasError=s=>!gasTable[s.site]?'该处没有大气配方，改用基岩矿脉':!gas(s)?'本地可用电路为 '+Object.keys(gasTable[s.site][2]).join('、'):grades.indexOf(s.grade)<grades.indexOf(gasTable[s.site][1])?'升至 '+gasTable[s.site][1]+' 或更高档位':'';
const collect=['采集一批',s=>gasError(s)||(!s.power?'恢复额定供电':!s.registered?'该气体未注册，检查整合包':s.free<amount(s)?'清空流体输出仓，至少需要 '+amount(s)+' mB 空间':''),s=>{s.free-=amount(s);return '运行 600 刻，收集 '+amount(s)+' mB '+gas(s)[0]}];
add({
  id:'atmosphere',title:'大气采集',intro:'给 GT 收集器选维度、机器档位与电路，核算 9 条配方的单批产量和仓容。',
  source:[envdoc,atmos,F+'environment/PlanetAtmospheres.java',F+'compat/industry/PlanetGasRecipes.java'],
  note:'按 512000 mB 进气、101325 Pa 标准压强和 4000 mB 等效体积上限计算。缺项时保留其他气体原份额。',
  fields:{site:choice('维度',Object.keys(sites),'火星'),grade:choice('收集器',grades,'IV'),circuit:['电路',17,17,25,1,''],free:count('空余仓容',8000,64000,'mB'),registered:['目标气体已注册',true],power:['稳定供电',true]},
  presets:[['土卫六错电路',{site:'土卫六',grade:'UV',circuit:17},0],['金星低电压',{site:'金星',circuit:23},0],['二氧化碳溢出',{free:3062},2]],
  stats:s=>[['气压',gasTable[s.site]?gasTable[s.site][0]+' Pa':'无采集配方'],['目标',gas(s)?.[0]||'无匹配'],['理论单批',amount(s)+' mB'],['可容纳',amount(s)?Math.floor(s.free/amount(s))+' 批':'—']],
  steps:[['配对电路',gasError,s=>'将提取'+gas(s)[0]+'，最低 '+gasTable[s.site][1]],['核对气体',s=>gasError(s)||(!s.registered?'目标流体缺少注册项':''),s=>'体积分数 '+Number((100*gas(s)[1]).toFixed(4))+'%，单批向下取整'],collect],
  actions:[collect,['适配当地设备',s=>!gasTable[s.site]?'无可用配方':'',s=>{s.circuit=Number(Object.keys(gasTable[s.site][2])[0]);s.grade=gasTable[s.site][1];return '已切至当地首个可用电路'}]]
});
const event=s=>events[s.site];
const pv=s=>s.flux*Math.max(0,Math.sin(s.alt*Math.PI/180))*(transmission[s.site]??1)*(1-s.intensity*event(s)[2]/100)*s.area*s.eff/100*s.visible/100;
const safeEvent=s=>s.site==='地球'||s.site==='木卫三';
const exposure=s=>s.cover||safeEvent(s)?0:Math.max(0,s.intensity-(s.dur>0&&s.shield?2:0));
add({
  id:'space-weather',title:'天气与地面光伏',intro:'把现场预报转换为个人暴露等级和阵列输出，比较进舱、装备防护屏与遮挡的影响。',
  source:[weatherdoc,envdoc,atmos,C+'environment/weather/SpaceWeather.java',C+'environment/weather/PlanetWeather.java',C+'core/celestial/PlanetEnvironment.java'],
  note:'手填当地强度与大气外直射辐照度，切换星体时保留测试光源以便比较。取水平板、无日食环境。省略星历求解、种子预报和伤害结算。',
  fields:{site:choice('地点',Object.keys(events),'火星'),intensity:count('现场强度',2,3),shield:['副手防护屏',true],dur:count('防护屏耐久',180,180),cover:['本人在安全舱内',false],flux:count('大气外直射',590,20000,'W/m²'),alt:['太阳高度角',60,-90,90,1,'°'],area:count('面板面积',10,500,'m²'),eff:count('转换效率',20,100,'%'),visible:count('局部可见度',100,100,'%'),load:count('设备负载',350,100000,'W')},
  presets:[['沙暴压低发电',{intensity:3},2],['防护屏损坏',{dur:0},1],['夜间停机',{alt:-10},2]],
  stats:s=>[['事件窗口',event(s)[0]+' '+event(s)[1]+' 秒'],['个人暴露',exposure(s)+' 级'],['气象损失',event(s)[2]*s.intensity+'%'],['发电功率',pv(s).toFixed(1)+' W']],
  steps:[['读取预报',()=>'',s=>'大气透过率 '+Number(((transmission[s.site]??1)*100).toFixed(2))+'%，面板单独计算'+(safeEvent(s)?'，本次极光不使玩家受伤':'')],
    ['检查野外作业',s=>exposure(s)>=2?'实验安全限制为 1 级，进舱或装备防护屏':'',s=>'个人暴露 '+exposure(s)+' 级'],
    ['核算供电',s=>pv(s)<s.load?'缺少 '+(s.load-pv(s)).toFixed(1)+' W，增大阵列或降低负载':'',s=>'余量 '+(pv(s)-s.load).toFixed(1)+' W']],
  actions:[['经历磨损检查',s=>safeEvent(s)?'极光不会磨损防护屏':s.cover||s.intensity<2||!s.shield||!s.dur?'仅在舱外、强度至少 2 且持有防护屏时磨损':'',s=>{s.dur--;return '经过一次 6 秒磨损检查，耐久减 1'}]]
});
// 各档钻井液、时间、倍率
const rigs={EV:[500,240,1],IV:[750,200,2],LuV:[1000,160,4],ZPM:[1500,120,8],UV:[2000,100,10]};
const rig=s=>rigs[s.grade],tier=s=>s.site==='地球轨道'?'IV':data(s)[8];
const miningYield=s=>Math.min(s.mode==='固体'?64:16000,s.base*rig(s)[2]);
const checkDeposit=s=>s.pending?'已接单，继续供电出料':s.site==='木星高轨'&&s.mode==='固体'?'木星高轨仅有流体矿脉':grades.indexOf(s.grade)<grades.indexOf(tier(s))?'此矿脉至少需 '+tier(s):!s.reserve||!s.base?'控制器区块无可开采储量':'';
add({
  id:'bedrock-rig',title:'基岩矿脉与钻机',intro:'对照五档钻机，在固体和流体矿脉上试验共享储量、停电保单和出料堵塞。',
  source:['docs/41-space-mining.md',F+'mining/MiningRig.java',F+'mining/SpaceMiningMachine.java',C+'mining/MiningDeposits.java'],
  note:'设同区块已勘探、结构合格，按 IA 标准矿脉门槛估算。基础产量和损耗由你指定，固体按件、流体按 mB。省略矿种随机抽取和 GT 超频。',
  fields:{site:choice('矿区',[...Object.keys(sites),'地球轨道'],'火星'),mode:choice('开采模式',['固体','流体']),grade:choice('钻机档位',grades,'IV'),reserve:count('剩余作业量',100,1000000),cost:count('每批耗损',1,100),base:count('基础产量',6,16000),mud:count('钻井液',2000,64000,'mB'),power:['额定供电',true],free:count('空余输出容量',64,64000),pending:count('已接单产量',0,16000)},
  presets:[['木星误采固矿',{site:'木星高轨',grade:'ZPM'},0],['IV 缺钻井液',{mud:749},1],['接单后断电',{pending:12,power:false,reserve:99,mud:1250},2],['出料堵塞',{pending:12,free:11,reserve:99,mud:1250},3]],
  stats:s=>[['矿脉门槛',tier(s)],['钻井液',rig(s)[0]+' mB'],['每批耗时',rig(s)[1]+' 刻'],['计划产量',miningYield(s)+(s.mode==='固体'?' 件':' mB')]],
  steps:[['定位矿脉',checkDeposit,s=>'控制器所在区块可采，倍率 ×'+rig(s)[2]],
    ['接单扣料',s=>checkDeposit(s)||(s.mud<rig(s)[0]?'补足 '+rig(s)[0]+' mB 钻井液':!s.power?'恢复额定供电':''),s=>{s.pending=miningYield(s);s.reserve=Math.max(0,s.reserve-Math.max(1,s.cost));s.mud-=rig(s)[0];return '已扣共享储量与钻井液，本批锁定 '+s.pending}],
    ['完成开采',s=>!s.pending?'先接单':!s.power?'恢复供电，已接批次保留':'',s=>'完成 '+rig(s)[1]+' 刻加工'],
    ['输出',s=>!s.pending?'没有待交付批次':s.free<s.pending?'扩大输出空间，当前批次继续保留':'',s=>{s.free-=s.pending;const n=s.pending;s.pending=0;return '交付 '+n+(s.mode==='固体'?' 件':' mB')}]],
  actions:[['螺丝刀切换',s=>s.pending?'等待已接批次交付':'',s=>{s.mode=s.mode==='固体'?'流体':'固体';return '模式切至'+s.mode+'，请按另一矿脉重填储量与基础产量'}]]
});
const habdoc='docs/41-planetary-habitats.md';
// 每秒电耗、氧耗、灌溉水、四塔间距
const habitats={'密封调节器':[600,4,3,0],'温室':[1200,12,10,0],'绿洲调节器':[5000,48,35,22],'殖民地中枢':[16000,160,120,46]};
const hab=s=>habitats[s.kind],split=s=>s.electro&&s.o2<hab(s)[1];
const habPower=s=>hab(s)[0]*(split(s)?3:1);
const sealError=s=>hab(s)[3]?(s.dist!==hab(s)[3]||!s.sealed?'同高度四座场塔须各距 '+hab(s)[3]+' 格':''):!s.sealed||s.size>1024?'修补破口，密封空间不超过 1024 个空气单元':'';
const supplyError=s=>sealError(s)||(s.fe<habPower(s)?'至少需要 '+habPower(s)+' FE':split(s)?s.water<hab(s)[1]*2?'水量不足以电解':'':s.o2<hab(s)[1]?'补氧或启用电解':'');
const grow=s=>s.press>=65&&s.temp>=5&&s.temp<=36&&s.humidity>=40;
const move=(n,t,by)=>n+Math.max(-by,Math.min(by,t-n));
function cycle(s,seconds){
  let uptime=0;
  for(let i=0;i<seconds;i++){
    const ok=!supplyError(s);
    if(ok){uptime++;s.fe-=habPower(s);if(split(s))s.water-=2*hab(s)[1];else s.o2-=hab(s)[1]}
    const wet=ok&&s.irrigate&&s.water>=hab(s)[2];
    if(wet)s.water-=hab(s)[2];
    s.press=move(s.press,ok?95:0,ok?12:!hab(s)[3]&&sealError(s)?14:5);
    s.temp=move(s.temp,ok?21:-40,ok?4:3);
    s.humidity=move(s.humidity,wet?100:0,wet?16:5);
  }
  return '经过 '+seconds+' 秒，正常供给 '+uptime+' 秒，舱压 '+s.press+' kPa';
}
add({
  id:'planet-habitat',title:'宜居调节与绿洲',intro:'切换密封舱、温室和场塔，按秒测试氧气、水、电解和灌溉，观察撤去供给后的变化。',
  source:[habdoc,F+'environment/HabitatController.java',F+'environment/Habitats.java',C+'environment/HabitatSeal.java'],
  note:'复现单机每秒补给与温湿压变化。实验室外界固定为 0 kPa、−40 °C，结构变动立即生效，忽略区域共享和密封扫描间隔。',
  fields:{kind:choice('设施',Object.keys(habitats)),sealed:['舱体完好或四塔齐全',true],size:count('密封空气单元',300,2048),dist:count('场塔离中心',22,60,'格'),fe:count('电量',250000,2000000,'FE'),o2:count('氧气',500,32000,'mB'),water:count('水',3000,32000,'mB'),electro:['氧不足时电解',true],irrigate:['灌溉',true],press:count('气压',0,95,'kPa'),temp:['温度',-10,-273,3000,1,'°C'],humidity:count('湿度',0,100,'%')},
  presets:[['舱体破口',{sealed:false,press:95,temp:21,humidity:80},0],['塔距不合格',{kind:'殖民地中枢'},0],['电解功率不足',{o2:0,fe:1700},1],['干燥温室',{kind:'温室',press:95,temp:21,irrigate:false},2]],
  stats:s=>[['每秒电耗',habPower(s)+' FE'],['每秒供氧',split(s)?'水 '+hab(s)[1]*2+' mB':'氧 '+hab(s)[1]+' mB'],['呼吸',s.press>=65?'可呼吸':'气压不足'],['耕种',grow(s)?'适宜':'条件不足']],
  steps:[['检查结构',sealError,s=>hab(s)[3]?'四塔距离符合要求':'舱内空气单元符合要求'],['运行 10 秒',supplyError,s=>cycle(s,10)],['检查耕种',s=>s.press<65?'舱压需达到 65 kPa':s.temp<5||s.temp>36?'温度应在 5 至 36 °C':s.humidity<40?'灌溉至湿度至少 40%':'',s=>'满足呼吸、温度与湿度要求']],
  actions:[['推进 1 秒',()=>'',s=>cycle(s,1)],['推进 10 秒',()=>'',s=>cycle(s,10)],['补充库存',()=>'',s=>{s.fe=2000000;s.water=s.o2=32000;return '电池与双罐已补满'}]]
});
const planError=s=>s.width>48||s.depth>48?'每边最多 48 格':s.mode==='整地'&&Math.abs(s.diff)>4?'整地挖填高度上限 4 格':s.mode==='改土'&&!s.climate?'先启用温湿适宜的火星宜居区':s.mode==='整地'&&!s.diff?'已与目标等高':'';
const work=s=>s.width*s.depth*(s.mode==='整地'?Math.abs(s.diff):1);
const material=s=>s.mode==='改土'?'土壤改良剂':s.mode==='铺路'?'路面':s.mode==='整地'&&s.diff>0?'泥土':'';
const nextCell=s=>s.done%64===0;
const workError=s=>planError(s)||(!s.near?'请回到施工区域':s.done>=work(s)?'此区域已完工':nextCell(s)&&!s.cells?'补充施工电池':material(s)&&!s.stock?'补充'+material(s):'');
function build(s,max){
  let n=0;
  while(n<max&&!workError(s)){if(nextCell(s))s.cells--;if(material(s))s.stock--;s.done++;n++}
  return '完成 '+n+' 格，'+(s.done>=work(s)?(s.mode==='浅渠'?'渠道已挖好，需另行接水':'作业完成'):workError(s)||'继续施工');
}
add({
  id:'terrain-engineering',title:'火星地表工程',intro:'从测绘选区直接开始整地、铺路、挖浅渠或改土，查看每批用料和施工暂停原因。',
  source:[habdoc,F+'environment/terrain/TerrainPlan.java',F+'environment/terrain/TerrainData.java',F+'environment/terrain/TerrainSelection.java'],
  note:'采用统一高差、无遮挡、可施工表土，正高差填土、负高差开挖。单任务每次最多处理 3 格，忽略多人共享预算与保护事件。变更选区需清零已完工数。',
  fields:{mode:choice('工程',['改土','铺路','整地','浅渠']),width:['宽度',8,1,64,1,'格'],depth:['长度',12,1,64,1,'格'],diff:['目标减现高',1,-10,10,1,'格'],near:['施工人在附近',true],climate:['宜居区运行且温湿适宜',true],stock:count('配套材料',96,10000),cells:count('施工电池',2,200),done:count('已完工',0,10000,'格')},
  presets:[['选区过宽',{width:49},0],['裸地改土',{climate:false},0],['第 65 格缺电',{cells:0,done:64,stock:32},1]],
  stats:s=>[['计划修改',work(s)+' 格'],['材料',material(s)||'无需材料'],['总需电池',Math.ceil(work(s)/64)+' 块'],['剩余修改',Math.max(0,work(s)-s.done)+' 格']],
  steps:[['预览工程',planError,s=>'需修改 '+work(s)+' 格，消耗材料 '+(material(s)?work(s):0)+' 份'],['执行施工',workError,s=>build(s,10000)],['验收',s=>planError(s)||(s.done!==work(s)?workError(s)||'仍有未完工程，请续建':''),s=>s.mode+'完成']],
  actions:[['执行一批',workError,s=>build(s,3)],['续建至暂停',workError,s=>build(s,10000)]]
});

// 遗址、行会与星球生态
const frontier=F+'frontier/',luna=frontier+'luna/ResonanceNode.java',moonDoc='docs/lunar-resonance.md';
add({
  id:'ruin-repair',title:'月火遗址修复',intro:'复原月面镜阵与火星泵站，组装遗址勘测仪，测试加载边界和一次性奖励。',
  source:['docs/39-lunar-and-martian-sites.md',F+'civilization/SiteConsole.java',F+'civilization/SurveyReader.java'],
  note:'镜阵与泵站按已到达现场处理，方向以朝内数量表示。略去穿越、敌对生物和真实地形搜索。校准件可复用，实物奖励按遗址共享。',
  fields:{mirror:count('朝内定向盘',2,2),cal:['已取得光学校准件',false],valve:count('朝内汇流阀',2,2),copper:count('铜锭',1),fixed:['泵已修好',false],membrane:count('滤膜',0),other:['EV 组装机和余料就绪',true],device:['持有勘测仪',false],loaded:['目标区块已加载',true],range:count('目标区块偏移',6,32,'区块')},
  presets:[['汇流阀未对齐',{cal:true,valve:1},1],['旧泵已领奖',{cal:true,fixed:true},2],['目标未加载',{device:true,loaded:false},3]],
  stats:s=>[['档案台',s.cal?'已读':'待解码'],['泵站',s.fixed?'已修复':'待修复'],['勘测仪',s.device?'就绪':'待组装']],
  steps:[['读取镜阵',s=>!s.cal&&s.mirror<2?'把两面定向盘转向档案台':'',s=>{if(s.cal)return '已有校准件';s.cal=true;return '取得远古光学校准件'}],
    ['修复泵站',s=>s.fixed?'':s.valve<2?'把两只阀门转向泵控台':!s.copper?'带上一枚铜锭':s.membrane===64?'腾出滤膜空间':'',s=>{if(s.fixed)return '泵已修复，只补水';s.fixed=true;s.copper--;s.membrane++;return '泄压并更换密封圈，获得陶瓷滤膜'}],
    ['组装勘测仪',s=>s.device?'':!s.cal||!s.membrane?'需校准件与滤膜，已领过的遗址不会重复掉落':!s.other?'准备望远镜、HV 传感器与两块不锈钢板':'',s=>{if(!s.device)s.membrane--;s.device=true;return '校准件保留，可用于月震测阵'}],
    ['扫描',s=>!s.device?'先取得勘测仪':!s.loaded||s.range>8?'接近并加载八个区块内的遗址起点':'',s=>'找到偏移 '+s.range+' 区块的已加载遗址']]
});
const forks=['a','b','c','d'],labels=['东北','东南','西南','西北'],lit=s=>forks.filter(k=>s[k]).length;
const strikes=labels.map((str,i)=>['敲'+str,s=>!s.intact?'补齐四支音叉并加载侧室':s.solo&&!s.whistle?'先取得回声哨，或改为空手':'',s=>{
  if(s.win)return '已完成合鸣，重听'+str+'音高';
  forks.forEach((k,j)=>{if(s.solo?i===j:(i+2)%4!==j)s[k]=!s[k]});
  return str+'拨动后亮起 '+lit(s)+' 支';
}]);
add({
  id:'lunar-forks',title:'弦月古都与四音谜题',intro:'点亮四区信标取得回声哨。空手敲击会同时翻转相邻音叉，持哨可单独调整。',
  source:[moonDoc,luna],note:'默认从只差东北一支的局面开始。可直接点下方四个操作练习空手解法，无须先取得哨子。首胜按整座鸣廊计。',
  fields:{beacons:count('已连通街区',4,4),whistle:['持有回声哨',false],solo:['使用回声哨',true],intact:['四座侧室完整',true],a:['东北',false],b:['东南',true],c:['西南',true],d:['西北',true],win:['已领首胜奖励',false]},
  presets:[['缺少街区',{beacons:3},0],['全暗开局',{a:false,b:false,c:false,d:false,solo:false},2],['仅剩对角',{a:true,b:false,c:true,d:false,solo:false},2]],
  stats:s=>[['点亮',lit(s)+' / 4'],['未亮',labels.filter((_,i)=>!s[forks[i]]).join('、')||'无'],['模式',s.solo?'单音':'联动'],['奖励',s.win?'已领取':'待合鸣']],
  steps:[['读取市图台',s=>!s.whistle&&s.beacons<4?'点亮古都全部四区的信标':'',s=>{s.whistle=true;return '可以用回声哨单独调整一支音叉'}],strikes[0],['中央合鸣',s=>s.win?'本座鸣廊已发奖':!s.intact||lit(s)!==4?'调整侧室音叉，直到四支全亮':'',s=>{s.win=true;return '获得 4 只风铃和 1 枚鸣月碎晶'}]],
  actions:strikes
});
add({
  id:'lunar-botany',title:'月面异星研究所',intro:'在同一座双螺旋分析台依次提交灰芽根和银绒苔，检查顺序错误与多人接力。',
  source:[moonDoc,luna],note:'研究进度按单台设备保存。模拟一名玩家接续另一人的样本，不模拟生物守卫。',
  fields:{root:count('灰芽根',1),moss:count('银绒苔',1),stage:choice('分析台',['待分析','已收根样','已完成']),seeds:count('种子与孢子各有',0,128)},
  presets:[['先交银绒苔',{moss:1},1],['队友漏带苔藓',{stage:'已收根样',moss:0},1],['已研究',{stage:'已完成'},0]],
  stats:s=>[['进度',s.stage],['下一份',s.stage==='待分析'?'灰芽根':s.stage==='已收根样'?'银绒苔':'无需样本'],['繁育成果',s.seeds+' 对']],
  steps:[['提交灰芽根',s=>s.stage!=='待分析'?'根样已登记，勿重复提交':!s.root?'采一份灰芽根':'',s=>{s.root--;s.stage='已收根样';return '根样已记录，队友可直接接力'}],
    ['提交银绒苔',s=>s.stage!=='已收根样'?'先确认分析台已收根样，物品保留':!s.moss?'缺少一份银绒苔':s.seeds>126?'留出两对位置':'',s=>{s.moss--;s.stage='已完成';s.seeds+=2;return '取得灰芽根种子与银绒苔孢子各两份'}],
    ['核对成果',s=>s.stage!=='已完成'?'先完成分析':'',s=>'此台研究已结束，不再重复发放样品']]
});
const mars=frontier+'mars/';
const stampCount=s=>s.stamps.toString(2).split('1').length-1;
const tradeError=s=>s.lock?'禁贸未结束，等待解禁':!s.stock?'等待商人补货':'';
const order=['无','灯果周转箱','盐渍灯果','封釉货瓮'];
const trades=['穹园社','盐井会','赤窑坊','驮运盟'].map((name,i)=>{
  const [field,amount]=[['fruit',6],['snow',4],['clay',3],['',0]][i];
  return [name,s=>tradeError(s)||(s.goods!==order[i]?'当前货物应为'+order[i]:field&&s[field]<amount?'需 '+amount+' '+['枚灯果','团雪球','团黏土'][i]:i===3&&s.coins>120?'陶币空间不足':''),
    s=>{if(field)s[field]-=amount;s.stamps|=1<<i;s.goods=order[(i+1)%4];if(i===3)s.coins+=8;return '完成'+name+'交易，得到'+(i===3?'8 枚陶币':s.goods)}];
});
add({
  id:'mars-guilds',title:'赤穹城四行会商路',intro:'依次周转灯果、调卤、封釉并向驮运盟结算，尝试禁贸或缺章情况下的兑换。',
  source:['docs/mars-city-redvault.md',mars+'GuildRecord.java',mars+'GuildTrader.java'],
  note:'按四家首项报价各做一次。签章掩码由 1、2、4、8 相加，对应四站。货源开关表示当前商户尚有报价，按 24000 刻周期补货。',
  fields:{fruit:count('灯果',6),snow:count('雪球',4),clay:count('黏土',3),goods:choice('手中货物',order),coins:count('陶币',0,128),stamps:count('签章掩码',0,15),stock:['商人有货',true],lock:count('禁贸剩余',0,1200,'刻'),emblems:count('盟印',0)},
  presets:[['缺雪球',{goods:order[1],snow:3,stamps:1},1],['少一枚签章',{stamps:7,coins:8},4],['联合禁贸',{lock:1200},0]],
  stats:s=>[['货物',s.goods],['签章',stampCount(s)+' / 4'],['陶币',s.coins+' 枚'],['禁贸',s.lock/20+' 秒']],
  steps:[...trades,['商约簿核销',s=>s.lock?'禁贸中':s.stamps!==15?'需四家不同签章':s.coins<8?'手持 8 枚陶币':s.emblems>60?'预留四块盟印位置':'',s=>{s.coins-=8;s.stamps=0;s.emblems+=4;return '兑换 4 块盟印，签章清空'}]],
  actions:[['触发禁贸',()=>'',s=>{s.stamps=0;s.lock=1200;return '重置为 1200 刻禁贸，签章作废'}],['等待解禁',()=>'',s=>{s.lock=0;return '已过禁贸期，需重新收集签章'}]]
});
const payout=s=>s.roll<55?0:s.roll<85?4:s.roll<98?24:128;
const lottery=['抽奖结算',s=>s.wanted?'通缉期间禁止抽奖':s.cool?'每人每秒一次':s.gems<8?'准备 8 颗无消失诅咒的绿宝石':s.gems+payout(s)-8>10000?'背包空间不足':'',s=>{s.gems+=payout(s)-8;s.cool=20;return '扣除 8 颗，返还 '+payout(s)+' 颗'}];
add({
  id:'mars-exchange',title:'火星星际交易所',intro:'复现持械警报、抽奖概率区间与金库电梯。电梯启动便触发全场通缉，取消行程仍会留案。',
  source:['docs/mars-exchange.md',frontier+'exchange/ExchangeLaw.java',frontier+'exchange/ExchangeTerminal.java'],
  note:'随机数为可指定的 0 至 99 整数。按单人观察场内警报，未模拟守卫战斗、黑市和楼层检测。实验步骤可独立跳转。',
  fields:{ticks:count('连续持械',0,100,'刻'),wanted:count('通缉剩余',0,48000,'刻'),gems:count('普通绿宝石',24,10000),roll:count('抽奖随机数',85,99),cool:count('抽奖冷却',0,20,'刻'),key:['持有本所钥匙',true],near:['留在电梯旁',true],moving:['电梯计时中',false],vault:['已到金库',false]},
  presets:[['持械三秒',{ticks:60},0],['抽奖冷却',{cool:10},1],['异地钥匙',{key:false},2],['途中走开',{near:false,moving:true,wanted:48000},3]],
  stats:s=>[['通缉剩余',s.wanted/20+' 秒'],['指定返还',payout(s)+' 颗'],['长期平均净额','−1.12 颗'],['电梯',s.moving?'计时中':s.vault?'金库':'二楼']],
  steps:[['检查持械',s=>s.ticks>=60?'已达警报阈值，触发通缉后等待解除':s.wanted?'通缉期间商人停业':'',s=>'未触发持械警报'],lottery,
    ['启动下行',s=>s.vault||s.moving?'已启动或抵达':!s.key||!s.near?'持本所钥匙站在电梯旁':'',s=>{s.wanted=48000;s.moving=true;return '已全场通缉，开始 30 秒倒计时'}],
    ['抵达金库',s=>!s.moving?'先启动电梯':!s.near||!s.key?'行程中断，取消后重新启动，通缉保留':'',s=>{s.moving=false;s.vault=true;s.cool=0;s.wanted=Math.max(0,s.wanted-600);return '已下行 600 刻，返回时无需钥匙'}]],
  actions:[['触发全场警报',()=>'',s=>{s.wanted=48000;return '通缉重置为 40 分钟'}],['取消电梯',s=>!s.moving?'电梯处于静止':'',s=>{s.moving=false;return '行程取消，通缉仍在'}],['收起武器并等待',()=>'',s=>{s.ticks=s.cool=s.wanted=0;return '已等至通缉和冷却结束'}]]
});
const fertile=s=>s.soil==='火星盐泥'?(!s.mars||!s.roof?'盐泥需要火星当地的顶盖遮蔽':''):s.light<9?'亮度需达到 9':!s.water?'需要水分，骨粉也无法绕过':'';
const mature=['推进至成熟',s=>s.age===7?'':fertile(s),s=>{if(s.age<7&&s.soil==='水培槽')s.water--;s.age=7;return '本轮作物成熟'}];
add({
  id:'mars-farming',title:'火星洞穴农业',intro:'比较盐泥、湿耕地和水培槽的生长门槛，观察采收留根与储水信号。',
  source:['docs/planetary-frontier.md',frontier+'agriculture/CavernCrop.java',frontier+'agriculture/HydroponicBed.java'],
  note:'快进累积成功的随机生长事件，跳过骨粉与种子额外掉落。湿耕地只取水分有无，收获数量由你指定。',
  fields:{crop:choice('作物',['灯笼果','盐薯']),soil:choice('种植床',['水培槽','火星盐泥','湿耕地']),mars:['位于火星',true],roof:['顶盖遮蔽',true],light:count('亮度',10,15),water:count('水分',2,4),age:count('生长阶段',2,7),yield:['本轮掉落',2,1,2,1,'个'],fruit:count('背包果实',0)},
  presets:[['无水水培槽',{water:0},0],['露天盐泥',{soil:'火星盐泥',roof:false},0],['弱光耕地',{soil:'湿耕地',light:8},0]],
  stats:s=>[['生长机会',fertile(s)?'暂停':s.age===7?'成熟':s.soil==='水培槽'?'1/3':s.soil==='湿耕地'?'1/6':'1/12'],['比较器',s.soil==='水培槽'?[0,4,8,12,15][s.water]:'—'],['果实',s.fruit+' 个']],
  steps:[['检查生长',s=>s.age===7?'':fertile(s),s=>s.soil+'条件合格'],mature,['空手采收',s=>s.age<7?'等待成熟':s.fruit+s.yield>64?'清空背包':'',s=>{s.age=s.crop==='灯笼果'?2:0;s.fruit+=s.yield;return '收获 '+s.yield+' 个'+s.crop+'，植株保留'}]],
  actions:[['用冰块补水',s=>s.soil!=='水培槽'||s.water===4?'需要未满的水培槽':'',s=>{s.water=Math.min(4,s.water+2);return '已补水，上限四格'}],mature]
});

const vdoc='docs/venus-glaze-city.md';
const heat=s=>s.flues<4?'在窑底四周补齐四根烟道':!s.venus&&!s.magma?'离开金星需在窑底装岩浆块':'';
const fire=['烧制 3 秒',s=>!s.stage||s.stage===3?'先装料或取出成品':heat(s),s=>{s.stage++;return '比较器输出 '+5*s.stage}];
add({
  id:'venus-kiln',title:'金星居民与地热釉窑',intro:'用地球样本换取熔釉料，测试四根烟道的供热、停火续烧与通行印奖励。',
  source:[vdoc,F+'venus/VenusGlazeworks.java',F+'venus/VenusResident.java'],
  note:'按一轮居民报价测试，默认交易额度充足。初始场景在金星，切换地点可演练搬迁后的供热。',
  fields:{samples:count('地球生态样本',4),tickets:count('交换凭证',0),mix:count('熔釉料',0),venus:['釉窑位于金星',true],magma:['窑底岩浆块',false],flues:count('导热烟道',4,4),stage:count('釉窑阶段',0,3),pass:['出窑手持通行印',true],glass:count('声纹琉璃',0),brick:count('嵌砖',0)},
  presets:[['样本不足',{samples:3},0],['半途失热',{stage:2,flues:3},4],['异地无热源',{venus:false,mix:2},2]],
  stats:s=>[['热源',heat(s)?'中断':'正常'],['比较器',s.stage*5+' / 15'],['声纹琉璃',s.glass+' 片'],['嵌砖',s.brick+' 块']],
  steps:[['购买凭证',s=>s.samples<4||s.tickets>=64?'准备 4 份样本和凭证空间':'',s=>{s.samples-=4;s.tickets++;return '换得一张凭证'}],
    ['兑换熔釉料',s=>!s.tickets||s.mix>62?'需一张凭证和两份空间':'',s=>{s.tickets--;s.mix+=2;return '取得两份熔釉料'}],
    ['入窑',s=>heat(s)||(s.stage?'窑内已有原料':!s.mix?'准备一份熔釉料':''),s=>{s.mix--;s.stage=1;return '阶段 1，比较器输出 5'}],fire,['继续烧制',...fire.slice(1)],
    ['取出成品',s=>s.stage!==3?'等到窑口转青':s.glass===64||(s.pass&&s.brick===64)?'腾出背包空间':'',s=>{s.stage=0;s.glass++;if(s.pass)s.brick++;return '获得声纹琉璃'+(s.pass?'与孔雀釉嵌砖，通行印保留':'')}]],
  actions:[fire]
});
const witness=(name,k)=>['见证'+name,s=>s[k]?'':s.glass<(s.peace?2:1)?'宣誓需琉璃，和平模式另备一片作见证':!s.peace&&!s.ash?'准备一份息烬':'',s=>{if(s[k])return '保留已有见证';s[k]=true;s.glass-=s.peace?2:1;if(!s.peace)s.ash--;return '获得'+name+'见证与 120 秒'+(k==='first'?'夜视':'抗性')}];
add({
  id:'venus-vows',title:'金星双誓与深井',intro:'见证两派誓约，探测硫晶洞并持印领取虹膜灯。可切换和平难度比较成本。',
  source:[vdoc,'docs/venus-wells.md',F+'venus/TempleAltar.java',F+'venus/DeepVenus.java'],
  note:'每步合并一次宣誓和一次见证，默认从未效忠开始且指南针就绪。只演练清场后的领奖路径，略去探针冷却与首领战斗。',
  fields:{glass:count('声纹琉璃',3),ash:count('息烬',2),peace:['和平模式',false],first:['采光见证',false],second:['镍环见证',false],distance:count('测量台距离',64,200,'格'),loaded:['测量台已加载',true],clear:['测量台与祭坛清场',true],pass:['持有通行印',false],claimed:['已领虹膜灯',false]},
  presets:[['和平模式缺琉璃',{peace:true,glass:1},0],['测量台超距',{first:true,second:true,distance:81},2],['重复领奖',{first:true,second:true,pass:true,claimed:true},3]],
  stats:s=>[['两派见证',Number(s.first)+Number(s.second)+' / 2'],['见证材料',s.peace?'声纹琉璃':'息烬'],['通行印',s.pass?'持有':'待领取'],['虹膜灯',s.claimed?'已领 8 盏':'未领']],
  steps:[witness('采光','first'),witness('镍环','second'),
    ['制作探针并取印',s=>s.pass?'':!s.glass?'为探针预留一片琉璃':!s.loaded||s.distance>80?'接近 80 格内已加载的测量台':!s.clear?'先驱散硫镜蛾':'',s=>{if(!s.pass)s.glass--;s.pass=true;return '已取得矿廊通行印'}],
    ['双誓圣坛',s=>s.claimed?'此角色已领取':!s.first||!s.second||!s.pass?'带上两份见证和通行印':!s.clear?'清除附近异兽':'',s=>{s.claimed=true;return '领取 8 盏虹膜灯，保留见证与通行印'}]]
});
const sorterError=s=>!s.mercury?'分选机仅在水星运行':s.fins!==2||!s.structure?'展开两片散热片，核对两侧各两段导热排和前后木桶':'';
const sortOre=['运行 5 秒',s=>sorterError(s)||(!s.on?'先装入陶瓷套环':s.signal?'移除红石信号':s.ore<2?'同一堆叠内需要两块原料':s.sand>=64?'清空出料桶':''),s=>{s.ore-=2;s.sand++;return '消耗两块同堆原料，产出一份虹晶砂'}];
add({
  id:'mercury-sorter',title:'水星热差分选',intro:'用当地岩石换陶瓷套环，展开散热片，复位掘进机并让分选线连续出砂。',
  source:['docs/mercury-frontier.md',frontier+'mercury/OreSorter.java',frontier+'mercury/DeltaMob.java'],
  note:'用单堆合格原料和单个输出堆叠测试，省略战斗与漏斗传输。原料可选黑石、玄武岩或水星岩。',
  fields:{mercury:['位于水星',true],ore:count('同堆原料',6),ring:count('套环',0),fins:count('已展开散热片',2,2),structure:['导热排和木桶齐全',true],on:['套环已安装',false],signal:['红石信号',false],sand:count('虹晶砂',0),sneak:['潜行交易',false],goods:count('已换建材',0)},
  presets:[['散热片收拢',{ring:1,fins:1},1],['红石暂停',{on:true,signal:true},2],['出料桶已满',{on:true,sand:64},2]],
  stats:s=>[['热差结构',sorterError(s)?'异常':'完整'],['可加工批次',Math.min(Math.floor(s.ore/2),64-s.sand)],['兑换产物',s.sneak?'弧光灯':'虹彩釉砖']],
  steps:[['巡光书记机',s=>s.ore<4||s.ring===64?'需四块同堆原料和套环空间':'',s=>{s.ore-=4;s.ring++;return '取得隔热陶瓷套环'}],
    ['安装套环',s=>sorterError(s)||(s.on?'已安装':!s.ring?'缺少陶瓷套环':''),s=>{s.on=true;s.ring--;return '分选机复位，附近掘进机停战'}],sortOre,
    ['兑换建材',s=>!s.sand||s.goods>60?'需要 1 份虹晶砂和 4 份建材空间':'',s=>{s.sand--;s.goods+=4;return '换得四件'+(s.sneak?'弧光灯':'虹彩釉砖')}]],
  actions:[sortOre]
});
const prox='docs/proxima-frontier.md';
const knot=['兑换种契结',s=>s.knots>=64?'先腾出空间':s.guide?s.caps<5?'向引路人交 5 朵霜灯菌':'':s.berries<6?'向育种师交 6 颗暮光莓':'',s=>{if(s.guide)s.caps-=5;else s.berries-=6;s.knots++;return '换得一个种契结'}];
add({
  id:'proxima-grove',title:'种庭与永夜灯驿',intro:'比较两种种契结交易，分别用于长夜菌饼与再生垂帷木，检查树冠净空。',
  source:[prox,frontier+'proxima/CanopyKeeper.java',frontier+'proxima/ProximaGameTests.java'],
  note:'按一轮菌饼与一棵树计算。树冠和土壤默认合格，以最小水平边长和总高度替代方块扫描。',
  fields:{berries:count('暮光莓',12),caps:count('霜灯菌',2),guide:['改向引路人换种契',false],knots:count('种契结',0),cakes:count('长夜菌饼',0),side:count('净空最短边',9,30,'格'),height:count('总净高',10,30,'格'),clear:['已加载且无障碍',true],tree:['垂帷木已长成',false]},
  presets:[['暮光莓不足',{berries:5},0],['净空差一格',{knots:1,side:8},3],['引路人缺货款',{guide:true,caps:4},0]],
  stats:s=>[['交易方',s.guide?'引路人':'育种师'],['种契结',s.knots+' 个'],['菌饼',s.cakes+' 份'],['树木',s.tree?'已栽种':'待栽种']],
  steps:[knot,['兑换菌饼',s=>!s.knots||s.caps<2?'需一枚种契结与两朵霜灯菌':s.cakes>62?'腾出两份空间':'',s=>{s.knots--;s.caps-=2;s.cakes+=2;return '取得两份长夜菌饼，每份提供 60 秒夜视'}],
    ['再换一枚',...knot.slice(1)],['树冠再生',s=>s.tree?'此处已有树木':!s.knots?'再换一枚种契结':!s.clear||s.side<9||s.height<10?'清空并加载 9 × 9 × 10 空间，保留种契结':'',s=>{s.knots--;s.tree=true;return '垂帷木已再生'}]],
  actions:[knot]
});
const pollinate=['掠虫授粉',s=>!s.grief?'开启生物破坏规则':s.berry>=2?'已成熟，无须授粉':'',s=>{s.berry++;return '暮光莓生长一阶段'}];
const forage=(name,key,damage)=>[name+'采食',s=>!s.grief?'开启生物破坏规则':!s[damage]?'健康动物不会采食':s[key]<2?'需成熟植株':'',s=>{s[key]=0;s[damage]=Math.max(0,s[damage]-3);return name+'恢复至多 3 点生命，植株回到幼苗阶段'}];
add({
  id:'proxima-fauna',title:'比邻星授粉与采食',intro:'让红光掠虫授粉，观察苔背兽和夜帷鹿恢复生命。独立测试移栽菌床的光照限制。',
  source:[prox,frontier+'proxima/Forage.java',C+'frontier/proxima/VeilFauna.java'],
  note:'阶段 0 到 2 分别为幼苗、生长、成熟。默认已到动物巡检时刻且在作用范围内，随机生长按一次成功判定处理，省略寻路与捕猎。',
  fields:{grief:['允许生物破坏',true],berry:count('暮光莓阶段',1,2),cap:count('霜灯菌阶段',2,2),beast:count('苔背兽损失生命',4,20),deer:count('夜帷鹿损失生命',2,20),light:count('菌床亮度',8,15),local:['原生土壤',true]},
  presets:[['禁止授粉',{grief:false},0],['健康苔背兽',{beast:0,berry:2},1],['霜灯菌未熟',{cap:1},2]],
  stats:s=>[['暮光莓',s.berry+' / 2'],['霜灯菌',s.cap+' / 2'],['菌床光照',s.local||s.light<=10?'适宜':'过亮']],
  steps:[pollinate,forage('苔背兽','berry','beast'),forage('夜帷鹿','cap','deer')],
  actions:[pollinate,['菌床生长',s=>s.cap===2?'已经成熟':!s.local&&s.light>10?'改用原生土或降到亮度 10 以内':'',s=>{s.cap++;return '菌床生长一阶段'}]]
});
const medusa=['购买盐海珠',s=>!s.ready?'等居民空闲并脱离战斗':!s.uses?'等待下一补货周期':s.gems<4||s.pearls>62?'需要四颗绿宝石和两个空位':'',s=>{s.uses--;s.gems-=4;s.pearls+=2;return '换得 2 颗木卫二盐海珠'}];
add({
  id:'europa-village',title:'木卫二玻璃聚落',intro:'在冰下海洋的聚落与水母人交换盐海珠、钢化玻璃和磁石，跟踪报价余量。',
  source:['docs/42-planetary-frontier.md',frontier+'europa/EuropaResident.java'],
  note:'Forge 1.20.1 的聚落交易。以单名居民同周期的基础价计算，省略 GT 运输、深海作战与涨价。',
  fields:{ready:['居民可交易',true],gems:count('绿宝石',20),pearls:count('盐海珠',0),glass:count('钢化玻璃',0,128),stone:count('磁石',0),uses:count('盐海珠报价余次',12,12),glassUses:count('玻璃报价余次',12,12),stoneUses:count('磁石报价余次',6,6)},
  presets:[['商人忙碌',{ready:false},0],['玻璃缺货',{pearls:4,glassUses:0},2]],
  stats:s=>[['盐海珠',s.pearls+' 颗'],['钢化玻璃',s.glass+' 块'],['磁石',s.stone+' 块']],
  steps:[medusa,['再买一组',...medusa.slice(1)],['兑换玻璃',s=>!s.ready||!s.glassUses?'确认居民与玻璃库存':s.pearls<3||s.glass>120?'需三颗盐海珠和八块玻璃空间':'',s=>{s.glassUses--;s.pearls-=3;s.glass+=8;return '获得八块钢化玻璃'}],['兑换磁石',s=>!s.ready||!s.stoneUses?'确认居民与磁石库存':s.gems<12||s.stone>=64?'需 12 颗绿宝石和磁石空间':'',s=>{s.stoneUses--;s.gems-=12;s.stone++;return '获得一块磁石'}]],
  actions:[medusa,['进入下个补货周期',()=>'',s=>{s.uses=s.glassUses=12;s.stoneUses=6;return '已跨过 24000 刻周期，报价次数重置'}]]
});
const bio=frontier+'biology/';
const eggs={'盐壳虫样本':'盐壳虫','高能生物能源脂肪':'冰原驮兽','晶体虫晶体':'晶体虫','硫翼掠兽的魔力之硫':'硫翼掠兽','硫镜蛾的魔力之硫':'硫镜蛾','无来源魔力之硫':'','末影之眼':'末影人','蜘蛛眼':'蜘蛛',牛肉:'牛',猪肉:'猪',羊肉:'羊',鸡肉:'鸡',兔肉:'兔',鳕鱼:'鳕鱼',鲑鱼:'鲑鱼',热带鱼:'热带鱼',河豚:'河豚',腐肉:'僵尸'};
const cloneError=s=>!eggs[s.donor]?'魔力之硫缺少供体来源':!s.cells||!s.samples?'需要一份克隆细胞和一份供体样本':s.out&&s.type!==eggs[s.donor]?'输出槽中有其他刷怪蛋':s.out>=64?'输出已满':'';
const clone=['克隆一枚',cloneError,s=>{s.cells--;s.samples--;s.out++;s.type=eggs[s.donor];return '获得'+s.type+'刷怪蛋'}];
add({
  id:'alien-cloner',title:'供体与克隆机',intro:'测试外星样本和原版供体的刷怪蛋映射，复现魔力之硫来源缺失和输出冲突。',
  source:[bio+'CloningMachine.java',bio+'BioResources.java',mars+'GuildTrader.java'],
  note:'按 Forge 的克隆机槽位规则计算。生熟肉共用供体名称。输出按常规无标签、每组 64 枚的刷怪蛋模拟。',
  fields:{donor:choice('供体',Object.keys(eggs)),samples:count('供体样本',2),cells:count('克隆细胞样本',2),type:choice('输出已有种类',Object.values(eggs).filter(Boolean)),out:count('输出数量',0)},
  presets:[['魔力之硫无标签',{donor:'无来源魔力之硫'},0],['供体冲突',{type:'蜘蛛',out:1},1],['无细胞',{cells:0},1]],
  stats:s=>[['供体识别',eggs[s.donor]||'无来源'],['可克隆',cloneError(s)?0:Math.min(s.samples,s.cells,64-s.out)],['输出',s.out?s.type+' × '+s.out:'空']],
  steps:[['识别供体',s=>!eggs[s.donor]?'选择有来源记录的样本':'',s=>'对应'+eggs[s.donor]+'刷怪蛋'],['检查槽位',cloneError,s=>'输入与输出相容'],clone],
  actions:[clone,['取走刷怪蛋',s=>!s.out?'槽位为空':'',s=>{const n=s.out;s.out=0;return '取走 '+n+' 枚'}]]
});
const push=(s,n)=>Math.min(s.fe,s.free,Math.min(512,s.rate)*n);
const send=['供电一秒',s=>!s.loaded||!push(s,20)?'确认有电量且邻接设备已加载、可接收':'',s=>{const n=push(s,20);s.fe-=n;s.free-=n;return '已向设备送出 '+n+' FE'}];
const fuel=['加入脂肪',s=>!s.fat?'缺少高能生物能源脂肪':s.fe>96000?'先释放 32000 FE 储能空间':'',s=>{s.fat--;s.fe+=32000;return '增加 32000 FE'}];
add({
  id:'biofuel-power',title:'生物脂肪发电',intro:'将高能脂肪转为 FE，测试四份燃料容量与邻接设备的每刻接收上限。',
  source:[bio+'BiofuelGenerator.java',bio+'BioResources.java'],
  note:'以一台恒定接收的设备模拟主动输电，省略六面轮转、被动抽取与 GT 转换。',
  fields:{fat:count('高能脂肪',4),fe:count('储能',0,128000,'FE'),free:count('设备空余容量',64000,1000000,'FE'),rate:count('设备接收上限',1000,8000,'FE/t'),loaded:['邻接设备已加载',true]},
  presets:[['不足整份空间',{fe:96001},0],['设备已满',{fe:32000,free:0},1]],
  stats:s=>[['可再加料',Math.floor((128000-s.fe)/32000)+' 份'],['下刻输出',(s.loaded?push(s,1):0)+' FE'],['剩余储能',s.fe+' FE']],
  steps:[fuel,['连接负载',send[1],s=>'实际每刻最多 '+push(s,1)+' FE'],send],actions:[send,fuel]
});

// 选定一处候选目标，以区段中心为观察点计算导航方位。
const bearing=s=>['南','西南','西','西北','北','东北','东','东南'][(Math.floor(Math.atan2(-s.x,s.z)*4/Math.PI+.5)+8)%8];
const inScan=s=>[s.x,s.z].every(v=>Math.abs(Math.floor((v+8)/16))<=1)&&Math.abs(Math.floor((s.y+8)/16))<=3;
add({
  id:'ant-tracker',title:'蚁群自动追踪器',intro:'向比邻星蚁人斥候购买追踪器，切换副手样本，测量建筑或实体矿石的方位。',
  source:[frontier+'proxima/SurveyTracker.java',frontier+'proxima/ProximaColonist.java'],
  note:'以所在区段局部坐标 (8,8,8) 为起点。建筑假定已由定位器找到。矿物只测试给定候选是否落入 3 × 3 × 7 个区段的加载范围。忽略高度边界和多目标择近。',
  fields:{gems:count('主手绿宝石',24),scout:['斥候清醒且空闲',true],tracker:['持有追踪器',false],sample:choice('副手样本',['原矿','矿石方块','宝石','空手找建筑','无效物品']),loaded:['候选矿区已加载',true],same:['保持同维度手持',true],x:['目标相对 X',16,-500,500,1,'格'],y:['目标相对 Y',-12,-300,300,1,'格'],z:['目标相对 Z',-20,-500,500,1,'格'],cd:count('追踪冷却',0,100,'刻'),locked:['已锁定目标',false]},
  presets:[['缺一颗绿宝石',{gems:23},0],['无效副手',{tracker:true,sample:'无效物品'},1],['区段外矿石',{tracker:true,x:24},1],['中途切维度',{locked:true,same:false},2]],
  stats:s=>[['扫描对象',s.sample==='空手找建筑'?'建筑':'矿石'],['候选方位',s.x||s.z?bearing(s):'原地'],['水平距离',Math.ceil(Math.hypot(s.x,s.z))+' 格'],['冷却',s.cd+' 刻']],
  steps:[['向斥候交易',s=>s.tracker?'':!s.scout||s.gems<24?'找空闲斥候，手持 24 枚绿宝石':'',s=>{if(!s.tracker)s.gems-=24;s.tracker=true;return '追踪器已就绪'}],
    ['扫描目标',s=>!s.tracker||s.cd?'手持追踪器并等待冷却':s.sample==='无效物品'?'换用矿样或清空副手':s.sample!=='空手找建筑'&&(!inScan(s)||!s.loaded)?'靠近目标矿区并加载周围区块':'',s=>{s.locked=true;s.cd=100;return '记录坐标与维度，冷却 100 刻'}],
    ['显示导航',s=>!s.tracker||!s.locked||!s.same?'在目标维度持续手持已锁定的追踪器':'',s=>{s.cd=Math.max(0,s.cd-20);return '一秒后，'+(s.x||s.z?bearing(s):'原地')+'，水平距离 '+Math.ceil(Math.hypot(s.x,s.z))+' 格'}]],
  actions:[['等待冷却',()=>'',s=>{s.cd=0;return '追踪器可再次使用'}]]
});
const control=s=>s.cd?'心灵控制器尚在冷却':s.target!=='普通生物'?'该目标无法控制，选择未雇佣的普通生物':!s.visible||s.range>6?'保持视线且距离不超过 6 格':s.active?'目标已受控制':'';
add({
  id:'ant-control',title:'蚁后心灵控制器',intro:'测试心灵控制器的目标豁免、六格视线判定，以及控制时长和道具冷却的差值。',
  source:[frontier+'proxima/MindController.java',frontier+'proxima/ProximaColonyTests.java'],
  note:'从取得蚁后掉落物后开始，默认目标存活且在同一维度，只测能否建立控制和计时，忽略生物 AI 行动。',
  fields:{target:choice('目标',['普通生物','受雇村民','追猎者','玩家']),visible:['视线畅通',true],range:count('目标距离',5,20,'格'),active:count('控制剩余',0,160,'刻'),cd:count('道具冷却',0,300,'刻'),pass:count('观察时长',160,300,'刻')},
  presets:[['村民已受雇',{target:'受雇村民'},0],['超出作用距离',{range:7},0],['效果结束仍冷却',{active:0,cd:140},0]],
  stats:s=>[['控制',s.active/20+' 秒'],['冷却',s.cd/20+' 秒'],['控制结束后仍需等',Math.max(0,s.cd-s.active)/20+' 秒']],
  steps:[['检查目标',control,s=>'目标符合条件'],['施加控制',control,s=>{s.active=160;s.cd=300;return '控制 8 秒，冷却 15 秒'}],['推进观察时间',s=>!s.active?'目前未控制目标':'',s=>{s.active=Math.max(0,s.active-s.pass);s.cd=Math.max(0,s.cd-s.pass);return s.active?'仍受控制':'控制到期'}]],
  actions:[['等待冷却结束',()=>'',s=>{s.active=s.cd=0;return '已等到效果与冷却全部结束'}]]
});
const closest=s=>{const vv=s.vx**2+s.vz**2;const t=vv?Math.max(0,Math.min(1,-(s.x*s.vx+s.z*s.vz)/vv)):0;return Math.hypot(s.x+s.vx*t,s.z+s.vz*t)};
add({
  id:'europa-barrier',title:'木卫二引力屏障',intro:'给投射物指定相对位置和每刻速度，检验下一刻是否穿过半径 2.5 格的屏障。',
  source:[frontier+'europa/GravityBarrier.java',frontier+'europa/EuropaGameTests.java'],
  note:'取玩家中心所在的水平截面，已在周围 6 格查询范围内。仅测试飞行路径主动拦截，忽略实体推开与实际命中事件。',
  fields:{x:['相对 X',5,-6,6,1,'格'],z:['相对 Z',1,-6,6,1,'格'],vx:['每刻 X 位移',-4,-16,16,1,'格'],vz:['每刻 Z 位移',0,-16,16,1,'格'],own:['本人发射',false],active:count('效果剩余',0,160,'刻'),cd:count('冷却剩余',0,1200,'刻'),gone:['已移除投射物',false]},
  presets:[['屏障冷却',{cd:100},0],['从侧面掠过',{active:160,cd:1200,z:3},1],['本人发射',{active:160,cd:1200,own:true},1]],
  stats:s=>[['最近距离',closest(s).toFixed(2)+' 格'],['轨迹',closest(s)<=2.5?'进入屏障':'未穿越'],['保护',s.active/20+' 秒'],['冷却',s.cd/20+' 秒']],
  steps:[['激活屏障',s=>s.cd?'等待 1200 刻冷却结束':'',s=>{s.active=160;s.cd=1200;return '屏障已开启，持续 8 秒'}],['路径拦截',s=>!s.active?'保护已过期':s.own?'本人投射物不参与主动拦截':s.gone?'投射物已消失':closest(s)>2.5?'轨迹未进入屏障，调整位置或速度':'',s=>{s.gone=true;return '已拦截并移除投射物'}],
    ['等待失效',s=>!s.active?'当前没有屏障':'',s=>{s.cd=Math.max(0,s.cd-s.active);s.active=0;return '效果结束，还需等待 '+s.cd/20+' 秒'}]]
});

})();
