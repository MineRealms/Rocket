// 独立演练使用固定输入重现单个系统，校验阶段只读，扣费发生在执行阶段。
(()=>{
'use strict'
const forge='forge/src/main/java/cn/minerealms/ImmersiveAstra/station/'
const common='common/src/main/java/cn/minerealms/ImmersiveAstra/station/'
const core=forge+'StationService.java', data=forge+'StationData.java'
const modular='docs/40-modular-orbital-station.md', risk=common+'StationRisk.java'
const add=spec=>lab({group:'轨道工程',...spec})
const num=(label,value,max,unit='',min=0)=>[label,value,min,max,1,unit]
const pick=(label,items,index=0)=>[label,items[index],items]
const ok=()=>''
const fmt=x=>Math.round(x).toLocaleString('zh-CN')
const need=s=>Math.max(0,s.quote-s.sent)+Number(!s.kitInOrbit)
const cargo=s=>Math.min(290,Math.max(0,s.quote-s.sent)+Number(s.kit&&!s.kitInOrbit),s.stock+Number(s.kit&&!s.kitInOrbit))
function loadCheck(s) {
  if(s.ready)return '站体已经就绪，请重置后再建'
  if(!s.match)return '请将 LP-2 指向原施工站编号'
  if(s.sent>s.quote)return '交付数超出当前货单，请核对站体版本'
  if(!need(s))return '已齐料，直接验收即可'
  return cargo(s)?'':s.sent===s.quote?'地面缺部署组件':'给施工仓补入货单指定的方块'
}
function batch(s){
  const n=cargo(s)
  const kit=Number(s.kit&&!s.kitInOrbit)
  s.stock-=n-kit
  s.sent+=n-kit
  if(kit){s.kit=false;s.kitInOrbit=true}
  return 'C-20 运抵 '+n+' 件，含服务舱共 '+(1100+n*10)+' kg'
}
add({
  id:'orbit-starter',title:'S-0 首站施工',intro:'将 LP-2 的无人 C-20 分批送到同一站，凑齐施工货单和部署组件，再让任务核心接管供能。',
  source:[core,'common/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvCargo.java',forge+'StationTemplate.java'],
  note:'按 Forge 施工顺序演练。844 是示例货单，实际总量取决于存档蓝图。只合计符合货单的方块，不模拟逐种配料、发射耗材和飞行时间。',
  fields:{
    quote:num('蓝图方块总数',844,3000,'块',1),stock:num('地面合格建材',880,3000,'块'),sent:num('轨道已交付',0,3000,'块'),
    kit:['地面有部署组件',true],kitInOrbit:['组件已在轨',false],match:['施工站编号相同',true],clear:['工地净空且已加载',true],sealed:['封闭舱口且核心成型',true],ready:['站体已就绪',false]
  },
  presets:[['两船后缺料',{sent:579,kitInOrbit:true,kit:false,stock:180},1],['漏装组件',{kit:false,sent:844},1],['换错站点',{match:false}],['验收受阻',{sent:844,kitInOrbit:true,kit:false,clear:false},2]],
  stats:s=>[['仍缺',need(s)+' 件'],['至少还需',Math.ceil(need(s)/290)+' 趟'],['单船上限','290 件'],['站况',s.ready?'就绪':need(s)?'待补料':'待施工']],
  steps:[
    ['核对货单',s=>!need(s)&&!s.ready&&s.sent===s.quote?'':loadCheck(s),s=>'每件 10 kg，扣除 1,100 kg 服务舱，本批可装 '+cargo(s)+' 件'],
    ['分批运抵',s=>s.ready?'站已建成':!s.match?'将货单绑回原站':s.sent>s.quote?'请核对已交付数量':!s.kit&&!s.kitInOrbit?'补入一件部署组件':s.stock+s.sent<s.quote?'地面还差 '+(s.quote-s.stock-s.sent)+' 块，可先单发一船':'',s=>{let n=0;while(need(s)){batch(s);n++}return '补运 '+n+' 趟后，组件与建材齐备'}],
    ['施工验收',s=>s.ready?'站已建成':need(s)||s.sent!==s.quote?'先核齐货单':!s.clear?'清空施工区并加载区块':!s.sealed?'关舱并检查任务核心结构':'',s=>{s.ready=true;return '部署组件已投入，初始储能 400,000 EU，氧气和吸收剂各 3,600'}]
  ],
  actions:[['只发一船',loadCheck,batch]]
})

// CabinDesign.count() 的舱体几何，加上 Gen 4 连接颈、灯具、机械臂和服务舱光伏板。
function cabin(s){
  const r=s.radius, d=s.depth
  const inside=(x,y)=>s.shape==='方形'?Math.max(x,y)<=r:4*(x*x+y*y)<=(2*r+1)**2
  let area=0,interior=0
  for(let x=-r;x<=r;x++)for(let y=-r;y<=r;y++){
    if(inside(Math.abs(x),Math.abs(y)))area++
    if(inside(Math.abs(x)+1,Math.abs(y)+1))interior++
  }
  const shell=2*area+(area-interior)*(d-2)
  const work=shell+24+2*(1+Math.floor((d-4)/5))+s.arms+(s.kind==='服务舱'?18:0)
  return {work,volume:interior*(d-2),eu:{EV:128,IV:512,LuV:2048}[s.tier]}
}
const remaining=s=>Math.max(0,cabin(s).work-s.done)
function available(s){
  const {eu}=cabin(s)
  return Math.max(0,Math.min(remaining(s),Math.floor((s.energy-5000)/eu)))
}
const workCheck=s=>!s.token?'请先提交已签发的舱段核心':s.paused?'工单已暂停，请恢复施工':!s.onSite?'让施工员回到已加载的本站':!s.clear?'移走施工位置上的方块或实体':!s.supplied?'向施工单补齐所有材料':s.done>cabin(s).work?'调整参数后需清零施工进度':remaining(s)&&!available(s)?'请留足 5,000 EU 并补足下一格耗电':''
function place(s,n){
  const {eu}=cabin(s)
  s.done+=n;s.energy-=n*eu
  return '装配 '+n+' 格，扣除 '+fmt(n*eu)+' EU，余 '+remaining(s)+' 格'
}
add({
  id:'orbit-cabin',title:'自定义舱段与机械臂',intro:'调整截面、舱深和机械臂数量，估算施工量，逐刻观察装配进度与停电边界。',
  source:[common+'CabinDesign.java',common+'CabinYard.java','docs/60-procedural-station-construction.md'],
  note:'取第四代舱段，只有贯通舱留尾口。估算机械臂放置数，不含起始转接件和电池。预设接口已授权并满足尺寸边界。模拟时可随时调参，实机提交后图纸锁定。',
  fields:{
    kind:pick('设计',['服务舱','贯通舱','加工舱']),shape:pick('截面',['圆形','方形']),tier:pick('结构等级',['EV','IV','LuV']),
    radius:num('半径',4,8,'格',3),depth:num('舱深',11,31,'格',7),arms:num('同级机械臂',2,3,'台',1),count:num('已有自定义舱',1,32,'间'),
    token:['已提交核心',false],supplied:['备料齐全',true],onSite:['施工员在场',true],clear:['工位净空',true],paused:['工单已暂停',false],
    energy:num('站内储能',800000,20000000,'EU'),done:num('已放置',0,4000,'格')
  },
  presets:[['刚好停电',{token:true,energy:5127},1],['未齐料',{token:true,supplied:false},1],['到达数量上限',{count:32}],['施工员离站',{token:true,onSite:false,done:12},2]],
  stats:s=>{const c=cabin(s);return [['主体净空',c.volume+' 格'],['放置进度',s.done+' / '+c.work],['余下耗电',fmt(remaining(s)*c.eu)+' EU'],['最快还需',Math.ceil(remaining(s)/(2*s.arms))+' 刻']]},
  steps:[
    ['提交核心',s=>s.count>=32?'本站已有 32 个自定义舱，请换站':s.token?'施工单已锁定，可直接进入放置阶段':s.done?'现场有已放置的方块，重置后再提交':!s.clear?'清空工位再提交':'',s=>{s.token=true;s.paused=false;return s.tier+' '+s.kind+' 已锁定，宽 '+(s.radius*2+1)+' 格，每格耗电 '+cabin(s).eu+' EU'}],
    ['安装首批',workCheck,s=>place(s,Math.min(2*s.arms,available(s)))],
    ['完成装配',s=>workCheck(s)||(s.count>=32?'本站已满':available(s)<remaining(s)?'若要一次完工，还需 '+fmt(remaining(s)*cabin(s).eu+5000-s.energy)+' EU，可先施工至停电':''),s=>{const message=place(s,remaining(s));s.count++;s.token=false;return message+'，舱段已登记'}]
  ],
  actions:[
    ['推进一刻',s=>workCheck(s)||(!remaining(s)?'已全部放置，请完成验收':''),s=>place(s,Math.min(2*s.arms,available(s)))],
    ['施工至电量下限',s=>workCheck(s)||(!remaining(s)?'已全部放置，请完成验收':''),s=>place(s,available(s))],
    ['补足施工电量',s=>s.energy>=remaining(s)*cabin(s).eu+5000?'当前电量足够':'',s=>{s.energy=remaining(s)*cabin(s).eu+5000;return '按剩余工作量充电，另预留 5,000 EU'}],
    ['暂停或恢复',s=>s.token?'':'没有施工中的工单',s=>{s.paused=!s.paused;return s.paused?'施工已暂停，站主可撤单':'施工已恢复'}],
    ['站主撤单',s=>!s.token?'没有施工中的工单':!s.paused?'请先暂停施工':'',s=>{s.token=false;s.paused=false;s.supplied=false;if(s.done)s.clear=false;return '按记录退回未用材料。'+(s.done?'已施工的 '+s.done+' 格保留，核心不补发':'尚未放置，重新签发核心')}]
  ]
})

function rights(s){
  if(s.archived)return []
  const out=[]
  if(s.owner||s.visitor||s.crew||s.team||s.engineer||s.cargo)out.push('进入')
  if(s.owner||s.crew||s.team)out.push('对接')
  if(s.owner||s.engineer)out.push('施工')
  if(s.owner||s.cargo)out.push('货运')
  if(s.owner||s.crew||s.team||s.engineer)out.push('调光')
  if(s.owner)out.push('变轨')
  return out
}
const deny=s=>s.archived?'站点已封存，请先恢复':!s.same?'目标站编号不符，按唯一编号重新选站':!rights(s).includes(s.op)?'缺少'+s.op+'权限，请由站主管理授权':''
add({
  id:'orbit-access',title:'多站管理与队伍授权',intro:'给同一名队员叠加访问、对接、施工或货运权限，检查改名、换站和封存后的操作范围。',
  source:[data,modular],
  note:'以独立空间站为例。队伍共享指已开启共享且为同队。这里只检查站点授权，载人资格和设施就绪另行验证。',
  fields:{op:pick('测试操作',['对接','进入','施工','调光','货运','变轨']),same:['目标站编号匹配',true],archived:['站点已封存',false],owner:['有效站主',false],team:['队伍共享',true],visitor:['访客',false],crew:['乘员',false],engineer:['工程员',false],cargo:['货运员',false],name:pick('站名',['天宫一号','轨道工坊','广寒港'])},
  presets:[['同队无货权',{op:'货运'},1],['同名异站',{same:false}],['工程员驾船',{team:false,engineer:true},1],['站主封存',{owner:true,archived:true}]],
  stats:s=>[['站态',s.archived?'封存':'开放'],['可用操作',rights(s).length+' / 6'],['本次判定',deny(s)?'拒绝':'允许']],
  steps:[
    ['核对目标',s=>!s.same?'同名不代表同站，请核对编号':s.archived?'恢复封存站后再操作':'',s=>s.name+' 的编号已核实'],
    ['核对权限',deny,s=>'允许'+rights(s).join('、')],
    ['执行前复核',deny,s=>s.name+' 已授权本次'+s.op+'操作']
  ],
  actions:[['模拟站主改名',s=>s.archived?'先恢复站点':'',s=>{s.name=s.name==='轨道工坊'?'广寒港':'轨道工坊';return '改名为'+s.name+'，编号和原有授权保留'}],['撤销个人角色',ok,s=>{s.visitor=s.crew=s.engineer=s.cargo=false;return '个人角色已清除，剩余可用操作为'+(rights(s).join('、')||'无')}]]
})

const life=s=>!s.ready?'先恢复站况并获得访问权':!s.energy?'给站体补电':!s.oxygen?'氧气已空，补充生命保障':!s.scrub?'吸收剂已耗尽，补充生命保障':!s.pressure?'眼部不在增压区，请穿舱外服并退回密封舱':''
const connect=s=>life(s)||(!s.neighbor?'相邻舱漏气，请先修好外壳':!s.clear?'移开舱口障碍':'')
add({
  id:'orbit-airlock',title:'生命保障与舱门联锁',intro:'检查眼部所在空间的气压、氧气与吸收剂，操作成对舱门，把漏气舱室隔离。',
  source:[core,forge+'airlock/StationPressure.java',modular],
  note:'取已配对的舱间门，以布尔值代入眼部位置和气密检测。独立测试门禁与补给，不计算流体扩散、舱外服时长或伤害。',
  fields:{ready:['就绪且有访问权',true],pressure:['眼部位于增压区',true],neighbor:['相邻舱气密',true],energy:num('站体储能',400000,8000000,'EU'),oxygen:num('氧气',3600,18000),scrub:num('吸收剂',3600,18000),kits:num('补给筒',2,64,'支'),clear:['舱口净空',true],door:['成对舱门已开',false]},
  presets:[['有氧但漏气',{pressure:false}],['吸收剂耗尽',{scrub:0}],['邻舱泄漏',{neighbor:false},1],['关门夹人',{door:true,clear:false},2]],
  stats:s=>[['舱内保护',life(s)?'不足':'有效'],['双门',s.door?'开启':'关闭'],['短缺指标',s.scrub===s.oxygen?'两者相同':s.scrub<s.oxygen?'吸收剂':'氧气']],
  steps:[
    ['检查呼吸环境',life,s=>'可在当前眼部位置获得舱内保护'],
    ['打开双门',connect,s=>{s.door=true;return '舱门已开，可以通过'}],
    ['清空并关门',s=>!s.clear?'先让人员完全离开门洞':'',s=>{s.door=false;return '舱室已隔离，重新检查当前气压'}]
  ],
  actions:[['用一支补给筒',s=>!s.ready?'请先恢复站况或访问权':!s.kits?'补给筒已用完':s.oxygen===18000&&s.scrub===18000?'氧气与吸收剂都已满':'',s=>{s.kits--;s.oxygen=Math.min(18000,s.oxygen+1800);s.scrub=Math.min(18000,s.scrub+1800);return '各补 1,800，上限各 18,000'}],['紧急隔离',s=>!s.clear?'舱口未清空':!s.door?'门已关闭':'',s=>{s.door=false;return '关闭成对门，检查本舱外壳'}]]
})

const local={HV:8,EV:16,IV:32}
function demand(s){
  const base=s.tier==='LuV'?4096+Math.min(24576,Math.ceil(s.volume/64)):{HV:128,EV:512,IV:2048}[s.tier]
  return s.device==='供暖'?Math.ceil(base/2):Math.ceil(base*parseInt(s.intensity)/100)
}
const cap=s=>({HV:512,EV:2048,IV:8192,LuV:32768}[s.tier]*32)
const margin=s=>s.buffer+(s.link&&s.assist?Math.max(0,s.energy-100000):0)
const linkCheck=s=>s.signal?'解除红石停机信号':s.buffer>cap(s)?'将缓存降至额定容量 '+fmt(cap(s))+' EU':s.tier==='LuV'&&!s.link?'LuV 核心必须贴靠所属站体':s.tier==='LuV'&&!s.volume?'没有已加载的登记密封舱，请修复气密':''
const fieldCheck=s=>linkCheck(s)||(margin(s)<demand(s)*(s.restart?5:1)?'还差 '+fmt(demand(s)*(s.restart?5:1)-margin(s))+' EU，站体保留十万 EU':'')
function runField(s,n){
  const cost=n*demand(s),extra=Math.max(0,cost-s.buffer)
  s.buffer=Math.max(0,s.buffer-cost);s.energy-=extra;s.restart=false
  return '运行 '+n+' 刻，缓存支出 '+fmt(cost-extra)+' EU，站电支出 '+fmt(extra)+' EU'
}
add({
  id:'orbit-fields',title:'人工重力与供暖',intro:'切换设备等级和重力强度，观察局部覆盖、全舱功耗及缺电后的重启条件。',
  source:['docs/orbital-field-control.md','forge/src/main/java/cn/minerealms/ImmersiveAstra/space/FieldDevice.java'],
  note:'单台设备在轨运行，结算期间无外接充电。只有 LuV 使用已密封体积，供暖忽略重力强度。回电时要求五刻余量，逐刻扣除。',
  fields:{tier:pick('设备等级',['HV','EV','IV','LuV'],1),device:pick('设备类型',['人工重力','供暖']),intensity:pick('重力强度',['25%','50%','75%','100%'],3),volume:num('登记密封体积',4096,2000000,'格'),buffer:num('设备缓存',1536,1048576,'EU'),energy:num('站体储能',420000,8000000,'EU'),assist:['允许站内补电',true],link:['所有权及贴靠有效',true],signal:['红石停机',false],restart:['处于缺电重启',true]},
  presets:[['仅差 1 EU',{buffer:2559,energy:100000},1],['核心脱离',{tier:'LuV',link:false}],['红石锁定',{signal:true}],['全站失压',{tier:'LuV',volume:0}]],
  stats:s=>[['需求',fmt(demand(s))+' EU/t'],['覆盖',local[s.tier]?local[s.tier]+'³ 格':fmt(s.volume)+' 格'],['可用电量',fmt(margin(s))+' EU'],['可维持',fieldCheck(s)?'0 刻':fmt(Math.floor(margin(s)/demand(s)))+' 刻']],
  steps:[['识别范围',linkCheck,s=>local[s.tier]?'每轴覆盖 '+(1-local[s.tier]/2)+' 到 +'+local[s.tier]/2+' 格':'仅覆盖已登记且密封的房间'],['核算启动余量',fieldCheck,s=>'需备 '+fmt(demand(s)*(s.restart?5:1))+' EU，缓存上限 '+fmt(cap(s))+' EU'],['运行一刻',fieldCheck,s=>runField(s,1)]],
  actions:[['观察一秒',s=>fieldCheck(s)||(margin(s)<20*demand(s)?'当前储能不足 20 刻，请先补电':''),s=>runField(s,20)],['充满设备缓存',ok,s=>{s.buffer=cap(s);return '按额定电压的 32 倍充满缓存'}]]
})

const recipes={
  '热控板':['中层','轨道组装舱','无额外环境',0,460,4,'承压层压板 2、铜板 4、铝板 4'],
  '承力环':['中层','轨道组装舱','工艺重力',512,600,2,'轨道装配座 2、承压层压板 2、钛板 4'],
  '校准导轨':['中层','轨道组装舱','工艺重力',512,480,4,'轨道装配座 2、钛板 4'],
  '微重力基板':['上层','轨道材料舱','真空',2048,700,4,'校准导轨 2、铌钛板 4、聚苯并咪唑 576 mB'],
  '低温分流总成':['上层','轨道材料舱','真空',2048,780,2,'承力环 1、热控板 2、LuV 电泵 2、铌钛板 2、聚苯并咪唑 576 mB'],
  '直线牵引驱动':['下层','精密组装舱','重力与洁净',8704,1400,3,'微重力基板 2、低温分流总成 2、ZPM 电动马达 2、ZPM 传感器 2、ZPM 电路 2']
}
const recipe=s=>recipes[s.product]
const moduleCheck=s=>!s.link?'修复主控至生产舱的连接':recipe(s)[0]==='下层'&&s.deck!=='含上下层'?'请完成下层甲板':recipe(s)[0]==='上层'&&s.deck==='仅中层'?'请完成上层甲板':''
function service(s){
  const [,,context,power]=recipe(s)
  return moduleCheck(s)||(power&&!s.closed?'关闭工艺服务舱门':context.includes('重力')&&!s.gravity?'接通 512 EU/t 工艺重力舱':context.includes('洁净')&&!s.clean?'接通 8,192 EU/t 洁净舱':context==='真空'&&!s.vacuum?'接通 2,048 EU/t 真空舱':s.supply<power?'服务供电还差 '+(power-s.supply)+' EU/t':'')
}
const runCheck=s=>service(s)||(!s.machine?'恢复配方机独立供电':!s.batch?'按所选配方补足一批原料':s.output+recipe(s)[5]>64?'清空输出槽后再开工':'')
function produce(s){
  const [,,,,ticks,n]=recipe(s)
  s.batch--;s.output+=n
  return ticks+' 刻后得到 '+n+' 件'+s.product+'，环境服务消耗 '+fmt(ticks*recipe(s)[3])+' EU'
}
add({
  id:'orbit-industry',title:'工业舱与工艺条件',intro:'在 IV 轨道组装舱、LuV 材料舱和 ZPM 精密组装舱中选一条配方，逐项核对甲板、环境服务与独立供电。',
  source:[common+'StationModule.java',forge+'gt/StationModuleRecipes.java',modular],
  note:'采用基础配方，无超频和并行。服务电力按独立舱已正确接线后的合计值计算。假设辅网和冷却充足。切换产品时请同时校正原料批数和输出库存。',
  fields:{product:pick('目标产品',Object.keys(recipes),1),deck:pick('已建甲板',['仅中层','含上层','含上下层'],2),link:['舱室与母站相连',true],closed:['服务舱门已关',true],gravity:['工艺重力舱',true],vacuum:['真空舱',true],clean:['洁净舱',true],supply:num('环境服务供电',8704,16384,'EU/t'),machine:['配方机有足额电力',true],batch:num('原料整批数',3,64,'批'),output:num('输出槽占用',0,64,'件')},
  presets:[['缺上层',{product:'微重力基板',deck:'仅中层'}],['只开洁净舱',{product:'直线牵引驱动',gravity:false},1],['服务欠电',{product:'低温分流总成',supply:2047},1],['输出堵塞',{output:63},2]],
  stats:s=>[['设施',recipe(s)[1]],['环境',recipe(s)[2]],['服务耗电',fmt(recipe(s)[3])+' EU/t'],['单批',recipe(s)[5]+' 件 / '+recipe(s)[4]+' 刻']],
  steps:[['对照配方',moduleCheck,s=>s.product+' 每批投入 '+recipe(s)[6]],['开启环境服务',service,s=>recipe(s)[2]+'，辅助环境需 '+recipe(s)[3]+' EU/t'],['执行一批',runCheck,produce]],
  actions:[['查看用料',ok,s=>recipe(s)[6]],['再做一批',runCheck,produce],['移走成品',s=>s.output?'':'当前输出槽为空',s=>{const n=s.output;s.output=0;return '移走 '+n+' 件成品'}]]
})

const load=s=>64*Number(s.assembly)+64*Number(s.smelter)+96*Number(s.materials)+128*Number(s.precision)
const heat=s=>3*Number(s.assembly)+5*Number(s.smelter)+6*Number(s.materials)+9*Number(s.precision)
const cooling=s=>4+3*s.radiators
const grid=s=>96+160*s.couplers
const net=s=>heat(s)-cooling(s)
const after=(s,t)=>t?Math.max(heat(s),s.heat+t*net(s)):s.heat
const gridCheck=s=>!load(s)?'请启用至少一座生产舱':load(s)>grid(s)?'辅网欠供 '+(load(s)-grid(s))+' EU/t，请加耦合器或关停部分生产舱':''
const cycleCheck=(s,t)=>gridCheck(s)||(after(s,t)>2400?'将超过 2,400 热量，请增设散热片或先降温':s.energy<t*load(s)?'站体电量还差 '+fmt(t*load(s)-s.energy)+' EU':'')
function cycle(s,t){
  s.energy-=t*load(s);s.heat=after(s,t)
  return '完成 '+t+' 刻，消耗 '+fmt(t*load(s))+' EU，热量达到 '+s.heat
}
add({
  id:'orbit-grid',title:'辅网负载与工业散热',intro:'组合同时开工的舱室，计算耦合器容量及散热余量，查出生产暂停的时刻。',
  source:[forge+'StationUtilities.java',core],
  note:'每刻先冷却再加热。按勾选的舱室同时运行计算，整段不能连续运行则先拦截。实机可能只有部分机器停工。省略光伏和机器自身用电。',
  fields:{assembly:['轨道组装',true],smelter:['轨道冶炼',true],materials:['材料加工',true],precision:['精密组装',true],couplers:num('有效耦合器',2,2,'台'),radiators:num('通畅且连续的散热片',7,18,'块'),heat:num('当前热量',1500,2400),energy:num('站体储能',800000,8000000,'EU'),ticks:num('连续观察',200,12000,'刻',1)},
  presets:[['少一个耦合器',{couplers:1}],['本刻过热',{radiators:0,heat:2390},1],['持续积热',{radiators:4,heat:1900},2],['储能不足',{energy:200},1]],
  stats:s=>[['辅网负载',load(s)+' / '+grid(s)+' EU/t'],['净热量',(net(s)>0?'+':'')+net(s)+' / 刻'],['热限前可跑',net(s)>0?Math.floor((2400-s.heat)/net(s))+' 刻':'热量稳定'],['所需散热片',Math.max(0,Math.ceil((heat(s)-4)/3))+' 块']],
  steps:[['接入辅网',gridCheck,s=>'容量剩余 '+(grid(s)-load(s))+' EU/t'],['运行一刻',s=>cycleCheck(s,1),s=>cycle(s,1)],['连续运行',s=>cycleCheck(s,s.ticks),s=>cycle(s,s.ticks)]],
  actions:[['停产冷却一秒',ok,s=>{s.heat=Math.max(0,s.heat-20*cooling(s));return '空载 20 刻后热量为 '+s.heat}],['运行一刻',s=>cycleCheck(s,1),s=>cycle(s,1)]]
})

const pv=s=>Math.min(480+30*s.cells, (16+s.cells)*0.22*s.sun*s.cos/100*s.visible/100)
const solarRate=s=>pv(s)*20-120-20*s.load
function solarRun(s,n){
  s.energy=Math.min(8000000,Math.max(0,Math.floor(s.energy+n*solarRate(s))))
  return n+' 秒后剩余 '+fmt(s.energy)+' EU'
}
add({
  id:'orbit-solar',title:'光伏供电与阴影续航',intro:'改变日照、入射角和服务舱有效光伏板数量，估算一段见光期能否撑过背阳段。',
  source:[core,common+'CabinYard.java','common/src/main/java/cn/minerealms/ImmersiveAstra/core/celestial/SolarPower.java'],
  note:'采用 Forge 母站每秒交换量，按 20 刻每秒计算，基础容量 800 万 EU。忽略储能扩容、其他进线及日照变化。阴影段按完全遮挡模拟。',
  fields:{sun:num('轨道辐照度',1361,5000,'W/m²'),cos:num('入射余弦',80,100,'%'),visible:num('太阳可见比例',100,100,'%'),cells:num('附加有效光伏板',0,576,'块'),load:num('额外负载',210,5000,'EU/t'),energy:num('初始储能',400000,8000000,'EU'),day:num('见光时长',120,3600,'秒',1),night:num('背阳时长',90,3600,'秒',1)},
  presets:[['全遮挡',{visible:0}],['持续亏电',{load:600},1],['背阳段太长',{night:400},2]],
  stats:s=>[['光伏折合',fmt(pv(s))+' EU/t'],['每秒净增',fmt(solarRate(s))+' EU'],['全黑续航',Math.floor(s.energy/(120+20*s.load))+' 秒'],['背阳需求',fmt((120+20*s.load)*s.night)+' EU']],
  steps:[
    ['检查受光',s=>pv(s)>0?'':'提高辐照度、入射余弦或太阳可见比例',s=>'光伏按 22% 转换，输出上限 '+(480+30*s.cells)+' EU/t'],
    ['见光充电',s=>solarRate(s)>0?'':'净发电不为正，请降低负载或增加有效光伏面积',s=>solarRun(s,s.day)],
    ['模拟背阳',s=>s.energy<=(120+20*s.load)*s.night?'背阳结束前电量耗尽，请增加储能或减少负载':'',s=>{s.energy-=(120+20*s.load)*s.night;return '背阳结束，余 '+fmt(s.energy)+' EU'}]
  ],
  actions:[['按当前日照运行一分钟',ok,s=>solarRun(s,60)]]
})


const dockCheck=s=>!s.authorized?'恢复驾驶员对接权和载人资格':s.passengers>1?'C-20 只有一个乘客席':s.bags>30?'移出超出 300 kg 的行李':!s.valid?'请移除有附加数据或装有内容的容器':''
const berth=s=>s.p1?'P1':s.p2?'P2':'无'
const approach=s=>dockCheck(s)||(s.lock==='无'?'先预约一个乘员泊位':!s.clear?s.wait>=120?'进近超时，安排返航后重试':'检查舱壁、P2 标记和进近区净空':'')
add({
  id:'orbit-dock',title:'C-20 接驳与乘员交接',intro:'检查私人行李、乘员资格与 P1/P2 预约，模拟锁定、解除约束和穿过增压通道。',
  source:['docs/station-docking-safety.md','common/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvCargo.java',modular],
  note:'以普通载人抵达为例，P1 优先是本页的选择。可用表示已安装且未被预约。约 120 秒按整秒模拟，跳过飞行和几何碰撞。',
  fields:{authorized:['载人资格及对接权',true],passengers:num('随行乘客',1,3,'人'),bags:num('私人行李',22,64,'件'),valid:['行李符合限制',true],p1:['P1 可用',true],p2:['P2 可用',true],lock:pick('本船预约',['无','P1','P2']),clear:['接口完好且净空',true],wait:num('进近受阻时间',0,120,'秒'),docked:['已硬锁定',false],pressure:['通道已增压',true],inStation:['人员已进站',false]},
  presets:[['两个泊位已满',{p1:false,p2:false}],['超重一件',{bags:31}],['锁定超时',{lock:'P1',p1:false,clear:false,wait:120},1],['进站通道失压',{lock:'P2',p2:false,docked:true,pressure:false},2]],
  stats:s=>[['行李',s.bags*10+' / 300 kg'],['预约',s.lock],['船况',s.docked?'锁定':s.lock!=='无'?'进近':'待预约'],['人员',s.inStation?'站内':'船内']],
  steps:[
    ['预约乘员口',s=>dockCheck(s)||(s.lock!=='无'?'已预约，可进近':berth(s)==='无'?'腾出 P1 或安装并腾出 P2':''),s=>{s.lock=berth(s);s[s.lock.toLowerCase()]=false;return '锁定预约 '+s.lock}],
    ['进近并锁定',approach,s=>{s.docked=true;return '硬锁定完成，解除约束并移至舱室中央'}],
    ['按住 G 进站',s=>approach(s)||(!s.docked?'等待硬锁定':!s.pressure?'恢复舱压后再开压力盖':''),s=>{s.inStation=true;return '人员已依次进站，'+s.lock+' 仍由本船占用'}]
  ],
  actions:[['再等 10 秒',s=>s.clear||s.docked||s.lock==='无'?'仅在进近受阻时等待':s.wait>=120?'进近超时，请安排返航':'',s=>{s.wait=Math.min(120,s.wait+10);return s.wait>=120?'超时，需返航':'继续等待净空'}],['中止进近并返航',s=>s.docked?'已锁定，请走正常离港流程':s.lock==='无'?'尚无预约':'',s=>{s[s.lock.toLowerCase()]=true;s.lock='无';s.wait=0;return '模拟返航结束，已释放本船泊位'}]]
})

function burn(s,dv){
  const mass=3500+s.cells*10+s.docked+0.8*s.fuel+1.14*s.lox
  const f=mass*(1-Math.exp(-dv/(350*9.80665)))/(0.8+1.8*1.14)
  return [Math.ceil(f),Math.ceil(f*1.8)]
}
function launchCheck(s,back){
  if(!s.ready)return '核对站主权限、站体气密、舱门和就绪状态'
  if(!s.commissioned)return '请先完成转移级服役'
  if(s.busy)return '等扩建、货运和在途服务船结束'
  if(back?s.phase!=='已回母站':s.phase!=='地球轨道')return back?'先让着陆器与原母站锁定':'请从地球轨道出发'
  if(s.energy<300000||s.oxygen<400||s.scrub<400)return '至少保留 300,000 EU，氧气和吸收剂各 400'
  const [f,o]=burn(s,back?4400:8800)
  return s.fuel<f||s.lox<o?'按当前起飞质量至少需燃料 '+fmt(f)+' mB、液氧 '+fmt(o)+' mB，调整后重新核算':''
}
function coast(s,back){
  const [f,o]=burn(s,4400)
  s.fuel-=f;s.lox-=o;s.energy-=48000;s.oxygen-=6;s.scrub-=6
  s.phase=back?'地球轨道':'月球轨道'
  return '变轨 120 秒，燃料支出 '+fmt(f)+' mB，液氧支出 '+fmt(o)+' mB，已抵达'+s.phase
}
add({
  id:'orbit-moon',title:'母站变轨与登月',intro:'从地球轨道给母站安装转移级，试算往返储备，驾驶着陆器取样后回到原母站，再返地球轨道。',
  source:[core,modular,'common/src/main/java/cn/minerealms/ImmersiveAstra/hv/HvCargo.java'],
  note:'按 Forge 无加速推进舱、普通未加注着陆器路线。质量取示例蓝图和手填停靠质量。每程合算燃烧并向上取整，忽略站内同期发电和日常消耗。去程检查含返航储备，着陆器需另备。',
  fields:{phase:pick('当前位置',['地球轨道','月球轨道','月面','已回母站']),ready:['站主、站况及闭舱合格',true],qualified:['轨道、真空与载人资格',true],stage:['携带转移级',true],commissioned:['转移级已服役',false],busy:['货运或扩建占用',false],lander:['有可用着陆器',true],cells:num('站体蓝图',844,5000,'格',1),docked:num('停靠总质量',3400,40000,'kg'),fuel:num('燃料',120000,200000,'mB'),lox:num('液氧',216000,360000,'mB'),energy:num('站内储能',1200000,8000000,'EU'),oxygen:num('氧气',3600,18000),scrub:num('吸收剂',3600,18000)},
  presets:[['缺真空资格',{qualified:false}],['回程储备不足',{commissioned:true,stage:false,fuel:30000,lox:54000},1],['着陆器缺氧',{phase:'月球轨道',commissioned:true,oxygen:899},2],['返航时有货船',{phase:'已回母站',commissioned:true,busy:true,lander:false},4]],
  stats:s=>{const [f,o]=burn(s,s.phase==='地球轨道'?8800:4400);return [['位置',s.phase],['门槛燃料',fmt(f)+' mB'],['门槛液氧',fmt(o)+' mB'],['单程时长','120 秒']]},
  steps:[
    ['转移级服役',s=>!s.ready||!s.qualified?'核对站况及轨道、真空和载人资格':!s.commissioned&&(!s.stage||s.energy<100000)?'带上转移级并准备 100,000 EU':'',s=>{if(s.commissioned)return '已服役，无需重复扣费';s.commissioned=true;s.stage=false;s.energy-=100000;return '安装转移级，扣除 100,000 EU'}],
    ['前往月球',s=>launchCheck(s,false),s=>coast(s,false)],
    ['部署并下降',s=>!s.ready||!s.qualified||s.phase!=='月球轨道'?'等待母站在月轨就绪并核实载人资格':!s.lander?'准备普通着陆器':s.fuel<1600||s.lox<2880||s.energy<200000||s.oxygen<900?'着陆器需要 1,600 mB 燃料、2,880 mB 液氧、200,000 EU 和 900 氧气':'',s=>{s.fuel-=1600;s.lox-=2880;s.energy-=200000;s.oxygen-=900;s.lander=false;s.phase='月面';return '着陆器已加注，登舱按 R 开始月面下降，落稳后按住 G 出舱'}],
    ['取样并回站',s=>s.phase!=='月面'?'先到达月面':!s.ready?'先恢复母站接驳条件':'',s=>{s.phase='已回母站';return '模拟就近取样并登舱，按 R 返回空间站，已重新对接'}],
    ['返回地球轨道',s=>launchCheck(s,true),s=>coast(s,true)+'，可换乘 C-20 返回地面']
  ],
  actions:[['补充生命保障',s=>s.oxygen===18000&&s.scrub===18000?'两项均满':'',s=>{s.oxygen=Math.min(18000,s.oxygen+1800);s.scrub=Math.min(18000,s.scrub+1800);return '模拟使用一支补给筒'}],['核算本程耗量',ok,s=>{const [f,o]=burn(s,4400);return '本程燃料 '+fmt(f)+' mB，液氧 '+fmt(o)+' mB，另需 48,000 EU 和氧气、吸收剂各 6'}]]
})

const odds={'地球':[150,75],'月球':[150,100],'小行星带':[150,150],'木星高轨':[300,75],'水星':[225,75]}
const roll=s=>s.random<odds[s.body][0]?'粒子':s.random<odds[s.body][0]+odds[s.body][1]?'碎片':'平静'
const paused=s=>!s.present?'需要有权限的真人在线且已离船':!s.idle?'站点在施工、航行或封存，计时暂停':''
const impact=s=>!s.engineer?'需要工程员或已启用的有效机器人':s.active?'先结清已有工单':s.cool?'撞击冷却尚未结束':s.space<8?'外表面需至少 8 格已加载直线净空':''
add({
  id:'orbit-risk',title:'空间天气与碎片撞击',intro:'固定一次随机抽值，改变母星和有人时长，比较粒子警报及碎片撞击能否触发。',
  source:[risk,'docs/station-risk.md'],
  note:'用手填的万分位整数代替游戏种子和站点编号产生的随机值。快进一次检查，未满足撞击条件代表本次抽中但无法开单。忽略目标抽选和后续检查。',
  fields:{body:pick('逻辑母体',Object.keys(odds)),present:['合格人员在站',true],idle:['站况允许计时',true],seconds:num('累计有人时长',1170,8640000,'秒'),random:num('抽值 0–9999',190,9999),engineer:['工程员或机器人可用',true],space:num('作业面净空',8,32,'格'),cool:num('撞击冷却',0,1800,'秒'),active:['有未结工单',false],event:pick('当前事件',['待检查','粒子','碎片','平静','粒子活动','已撞击'])},
  presets:[['空站暂停',{present:false}],['维修冷却',{seconds:1200,cool:1200},1],['作业面被挡',{seconds:1200,space:7},1],['无人处理',{engineer:false,seconds:1200},1]],
  stats:s=>[['粒子概率',odds[s.body][0]/100+'%'],['碎片概率',odds[s.body][1]/100+'%'],['本次抽值',roll(s)],['状态',s.event]],
  steps:[
    ['快进到检查点',s=>paused(s)||(s.seconds>=8640000?'请调低累计时长':''),
      s=>{const dt=Math.max(1200,60*(Math.floor(s.seconds/60)+1))-s.seconds;s.seconds+=dt;s.cool=Math.max(0,s.cool-dt);return '推进 '+dt+' 个有人秒，进入第 '+(1+(s.seconds-1200)/60)+' 次检查'}],
    ['抽取事件',s=>paused(s)||(s.seconds<1200||s.seconds%60?'请推进到有人满 20 分钟后的整分钟检查点':roll(s)==='碎片'?impact(s):''),s=>{s.event=roll(s);return s.event==='粒子'?'粒子活动提前 45 秒预警':s.event==='碎片'?'碎片撞击提前 10 秒预警':'本轮平静'}],
    ['结算预警',s=>paused(s)||(s.event==='碎片'?impact(s):['平静','粒子'].includes(s.event)?'':'请重新抽取事件'),s=>{if(s.event==='碎片'){s.active=true;s.event='已撞击';return '新增一张维修工单，产生 8° 偏差，承压外壳保留'}if(s.event==='粒子'){s.event='粒子活动';return '粒子活动持续 90 个有人秒，暂停外勤、自动维修和新精密任务'}return '下一轮相隔 60 个有人秒'}]
  ]
})

const robot=s=>s.mode==='IV 机器人'
const repairCheck=s=>!s.present?'请让合格人员回站':!s.open?'当前没有未结工单':!s.target?'核对外侧工作面与视线，清除遮挡':s.weather?'等粒子活动结束':!s.parts?'补充对应工单备件':robot(s)?!s.bot?'在已成型的 IV 组装舱站点安装并启用机器人':s.busy?'等待泊位交接和姿控脉冲结束':s.energy<230400?'机器人作业前至少需 230,400 EU':'':!s.suit?'检查工程权、供氧、舱外服电量和站务检测器':''
function flywheel(s,seconds){
  s.drift=Math.max(0,s.drift-20*seconds)
  return '飞轮恢复 '+seconds+' 秒，余 '+(s.drift/100).toFixed(2)+'°'
}
add({
  id:'orbit-repair',title:'舱外维修与姿态回正',intro:'同一受损面分别用舱外服和 IV 机器人维修，检查备件、站电及姿控与维修的独立进度。',
  source:[risk,'docs/station-risk.md'],
  note:'计时采用连续有人作业，姿态按基础飞轮同时恢复。切换模式时备件数指对应背包或专用库的库存。忽略主动喷口、手动中断及舱外服续航。',
  fields:{mode:pick('维修方式',['手工出舱','IV 机器人']),damage:pick('受损部位',['舱壁','光伏板']),open:['工单未结',true],parts:num('匹配备件',1,64,'件'),present:['在站有人且可计时',true],target:['外侧作业面有效',true],suit:['装备和工程权限有效',true],bot:['机器人已就绪',true],busy:['泊位交接或姿控脉冲',false],weather:['粒子活动中',false],energy:num('站内储能',240000,8000000,'EU'),drift:num('偏差百分之一度',800,800)},
  presets:[['少 1 EU',{mode:'IV 机器人',energy:230399}],['没有舱外服',{suit:false}],['粒子干扰',{weather:true},1],['机器人缺件',{mode:'IV 机器人',parts:0},1]],
  stats:s=>[['所需备件',s.damage==='舱壁'?'舱壁补片':'封装电池串'],['工时',robot(s)?'40 秒':'10 秒'],['维修用站电',robot(s)?'102,400 EU':'0 EU'],['姿态偏差',(s.drift/100).toFixed(2)+'°']],
  steps:[
    ['核实工单',repairCheck,s=>robot(s)?'每刻 128 EU，完工后保留至少 128,000 EU':'持站务检测器连续瞄准指定外表面 10 秒'],
    ['完成维修',repairCheck,s=>{s.parts--;s.open=false;if(robot(s))s.energy-=102400;return '消耗一件备件，撞击冷却 30 个有人分钟。'+flywheel(s,robot(s)?40:10)}],
    ['等待姿态回正',s=>!s.present?'需有人在站':'',s=>flywheel(s,Math.ceil(s.drift/20))]
  ],
  actions:[['飞轮运行 5 秒',s=>!s.present?'需有人在站':!s.drift?'姿态已回正':'',s=>flywheel(s,5)]]
})

const crystal=48000, pulse=524288
const warpCheck=s=>!s.orbit?'设备只能在就绪、静止的轨道站运行':s.x%16||s.z%16?'西北角 X、Z 均需对齐 16 的整数倍':!s.structure?'检查四个区块、仓口、维护和光路':''
const powerCheck=s=>warpCheck(s)||(!s.running?'请先升场':!s.outputs?'没有线路接受电力，晶匣保持原状':s.outputs*s.ticks>s.balance+s.items*crystal?'晶匣余量不足，请缩短供电时长或补入晶匣':'')
function deliver(s){
  const requested=s.outputs*s.ticks
  const items=Math.max(0,Math.ceil((requested-s.balance)/crystal))
  s.items-=items;s.balance+=items*crystal-requested
  return '装入 '+items+' 枚新晶匣，实际输出 '+fmt(pulse*requested)+' EU'
}
add({
  id:'orbit-warp',title:'扭曲场发电机',intro:'校验四区块电站选址、UV 启动仓和分路负载，按实际接收的能量包核算晶匣寿命。',
  source:['docs/69-warp-field-and-orbital-assembly.md'],
  note:'假设 32 × 32 × 20 结构四个动力仓齐全，每条接收线路每刻持续接收一包 UV，忽略各仓启动缓冲。供电前先核算整段库存。',
  fields:{orbit:['静止且就绪的轨道站',true],x:num('西北角 X',32,65536,'格',-65536),z:num('西北角 Z',16,65536,'格',-65536),structure:['结构、维护和光路正常',true],startup:num('启动仓储能',64000000,128000000,'EU'),running:['已完成升场',false],outputs:num('接收线路',4,4,'路'),items:num('备用相位晶匣',2,256,'枚'),balance:num('在用晶匣余量',0,48000,'包'),ticks:num('供电时长',12000,48000,'刻',1)},
  presets:[['跨错区块',{x:33}],['启动仓缺电',{startup:63999999},1],['拒收待机',{running:true,outputs:0},2],['余量差一包',{running:true,balance:47999,items:0},2]],
  stats:s=>[['接收上限',fmt(s.outputs*pulse)+' EU/t'],['在用余包',fmt(s.balance)],['含备用续航',s.outputs?fmt(Math.floor((s.items*crystal+s.balance)/s.outputs/20))+' 秒':'待机'],['晶匣总数',s.items+Number(s.balance>0)+' 枚']],
  steps:[
    ['核验选址',warpCheck,s=>'北向主控位于 X '+(s.x+15)+'，Z '+s.z+'，四路 UV 独立输出'],
    ['升场',s=>warpCheck(s)||(!s.running&&s.startup<64000000?'启动仓还差 '+fmt(64000000-s.startup)+' EU':''),s=>{if(s.running)return '已完成升场';s.startup-=64000000;s.running=true;return '耗电 64,000,000 EU，200 刻完成升场'}],
    ['按需输出',powerCheck,deliver]
  ],
  actions:[['再供电一段',powerCheck,deliver]]
})

})();
