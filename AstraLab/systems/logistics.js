(()=>{
'use strict';
const common='common/src/main/java/cn/minerealms/ImmersiveAstra/';
const forge='forge/src/main/java/cn/minerealms/ImmersiveAstra/';
const freight=forge+'freight/FreightData.java',cargo=common+'hv/HvCargo.java',routeDoc='docs/42-freight-dispatch.md';
const transit=common+'core/celestial/TransitPlan.java',shipyardDoc='docs/orbital-shipyard.md';
const add=spec=>lab({...spec,group:'运输与自动化'});
const n=(label,initial,max,unit='',min=0)=>[label,initial,min,max,1,unit];
const pick=(label,options,selected=options[0])=>[label,selected,options];
const ready=()=>'',vehicle=()=>pick('运载器',['C-20','H-40']),material=()=>pick('物料种类',['物品','流体']);
const unit=s=>s.kind==='流体'?' mB':' 件',heavy=s=>s.ship==='H-40',cap=s=>(heavy(s)?1340:290)*(s.kind==='流体'?10:1);
const orderQty=s=>Math.max(0,Math.min(s.batch,s.target-s.stock,s.supply-s.keep,290,s.free));
const refill=s=>s.stock<s.target&&(s.active||s.stock<s.low);
add({
 id:'route',title:'航线卡与补货水位',intro:'按发货总线、LP-2、收货总线的顺序绑定一张卡，调节何时补货和每趟装多少。',
 source:[routeDoc,freight,cargo],note:'只算一条 C-20 物品自动补货线的下一单。站点和套件就绪，筛选已匹配，最小批次等待期设为 30 秒。上行与下行各绑一张卡。距离按两点直线计算。',
 fields:{dir:pick('线路方向',['地面上行','轨道下行']),ground:n('地面端距发射台',32,180,'格'),orbit:n('轨道端距站心',40,220,'格'),rights:['两端货权有效',true],
 supply:n('货源库存',420,4096,'件'),keep:n('源端保留',20,4096,'件'),stock:n('收货端库存',8,4096,'件'),free:n('收货端空位',360,4096,'件'),
 low:n('启动库存',32,4096,'件'),target:n('目标库存',128,4096,'件',1),batch:n('单批上限',128,4096,'件',1),minimum:n('最小批次',16,4096,'件',1),
 wait:n('已等候',0,600,'秒'),active:['本轮补货已启动',false],pending:n('本次预留',0,290,'件')},
 presets:[['距离刚好 96 格',{ground:96},1],['刚好达到启动线',{stock:32},2],['只凑齐 8 件',{supply:28},2],['跨站无货权',{rights:false},0]],
 stats:s=>[['补货状态',s.pending?'已预留':refill(s)?'有需求':'暂缓'],['目标缺口',Math.max(0,s.target-s.stock)+' 件'],['本单', (s.pending|| (refill(s)?orderQty(s):0))+' 件']],
 steps:[
 ['登记发货端',s=>!s.rights?'补齐源端授权与站点货权':'',s=>s.dir+'，已记录发货总线'],
 ['绑定 LP-2',s=>s.ground>=96?'地面端到 LP-2 须小于 96 格':s.orbit>=128?'轨道端到站心须小于 128 格':'',()=> '两端距离通过，已连接发射台与收货端'],
 ['计算补货',s=>s.pending?'本单已预留，请勿重复出单':s.low>s.target||s.minimum>s.batch?'启动线不得高于目标，最小批次不得超过上限':!refill(s)?'库存未低于启动线，或已达到目标。可模拟消耗':!orderQty(s)?'检查货源保留量和收货空位':orderQty(s)<Math.min(s.minimum,s.batch,s.target-s.stock,290)&&s.wait<30?'实际可发量未达最小批次，可等满 30 秒再发':'',s=>{s.pending=orderQty(s);s.supply-=s.pending;s.active=true;return '已从源端预留 '+s.pending+' 件'}],
 ['签收并复核',s=>!s.pending?'先预留一批货物':!s.rights||s.free<s.pending?'恢复货权并腾出整批空位':s.stock+s.pending>4096?'超出演练库存上限，请下调库存':'',s=>{s.stock+=s.pending;s.free-=s.pending;s.pending=0;s.active=s.stock<s.target;s.wait=0;return s.active?'尚未达到目标，下一批继续补货':'已达目标，本轮补货停止'}]],
 actions:[['等满 30 秒',ready,s=>{s.wait=Math.max(30,s.wait);return '小批量可在等待期满后发出'}],['消耗 16 件',s=>!s.stock?'收货端已空':'',s=>{const x=Math.min(16,s.stock);s.stock-=x;s.free=Math.min(4096,s.free+x);return '收货端消耗 '+x+' 件'}]]
});

const mass=s=>(heavy(s)?2600:1100)+s.amount*(s.kind==='流体'?1:10);
add({
 id:'uplink',title:'火箭上行与退货',intro:'对比 C-20 与 H-40 的载荷预算，复现靠泊后收货端突然满仓、超时携货返航的情况。',
 source:[routeDoc,'docs/51-h40-lp3-design.md',cargo,freight],note:'固定运单，默认货物已预留、发射台有燃料。空位指飞船抵达后的现场容量。满仓可等候或恢复接收，达到等候期限仍无法签收才随船退回。',
 fields:{ship:vehicle(),kind:material(),amount:n('运单数量',240,16000,'',1),pad:['对应发射台就绪',true],berth:pick('目标泊位',['F1','H1']),room:n('抵达时可接收',400,16000),wait:n('卸货受阻时长',0,2400,'刻'),back:n('退货端可接收',400,16000),
 phase:pick('货物位置',['源端预留','在途','靠泊','已签收','返航待退','已退回'])},
 presets:[['C-20 多一件',{amount:291},0],['重型泊位不配套',{ship:'H-40',amount:1000,phase:'在途',room:1340},1],['接收端满仓',{phase:'靠泊',room:0,wait:1200},2],['退货也堵塞',{phase:'返航待退',wait:2400,back:0,room:0},3]],
 stats:s=>[['单趟上限',cap(s)+unit(s)],['含舱质量',mass(s)+' kg'],['质量余量',((heavy(s)?16000:4000)-mass(s))+' kg'],['货物',s.phase]],
 steps:[
 ['校验并发射',s=>s.phase!=='源端预留'?'请选择源端预留的运单':!s.pad?'检查套件和发射台':s.amount>cap(s)?'超出单趟上限，减量或换用 H-40':'',s=>{s.phase='在途';return s.ship+' 已起飞'}],
 ['对接货口',s=>s.phase!=='在途'?'先发射，或将位置设为在途':s.berth!==(heavy(s)?'H1':'F1')?'切换至 '+(heavy(s)?'H1 重型环':'F1 服务臂'):'',s=>{s.phase='靠泊';return '硬锁成功，等待实物入库'}],
 ['等待签收',s=>s.phase!=='靠泊'?'飞船还未靠泊':s.room<s.amount&&s.wait<2400?'整批空位不足，还可等待 '+(2400-s.wait)+' 刻':'',s=>{if(s.room<s.amount){s.phase='返航待退';return '等待期满，原单未签收，携货返航'}s.room-=s.amount;s.phase='已签收';return '签收 '+s.amount+unit(s)}],
 ['回收与结单',s=>!['返航待退','已签收'].includes(s.phase)?'先完成卸货判定':s.phase==='返航待退'&&s.back<s.amount?'货物暂存账本，请腾出源端空位':'',s=>{if(s.phase==='已签收')return '签收量已记账，返回舱回收';s.back-=s.amount;s.phase='已退回';return '退回全部货物，签收量为零'}]],
 actions:[['等到期限',s=>s.phase!=='靠泊'||s.room>=s.amount?'仅在靠泊且卸货受阻时可等待':'',s=>{s.wait=2400;return '已等 2,400 刻，可再次判定签收'}],['清理接收端',ready,s=>{s.room=Math.max(s.room,s.amount);return '空位已满足整单需求'}]]
});

const unloadCost=s=>heavy(s)?32768:8192;
const dockErr=s=>!s.formed?'恢复回收坞成型并清空落区':s.bus!==1?'把接收总线装在主控后 1 格':s.depth!==(heavy(s)?7:5)?'该型号落点应在主控后 '+(heavy(s)?7:5)+' 格':'';
add({
 id:'return-dock',title:'下行返航与卸货',intro:'从轨道提货，追踪着陆、实物入库、回收三个不同的信号，排查已到货却无法签收的原因。',
 source:[routeDoc,'docs/51-h40-lp3-design.md',forge+'freight/ReturnDockMachine.java',freight],note:'只模拟选定独立回收坞的物品运单。C-20 还可走原 LP-2 路径。H-40 下行必须配重型坞。',
 fields:{ship:vehicle(),formed:['回收坞成型且净空',true],bus:n('总线在主控后',1,10,'格'),depth:n('落点在主控后',5,12,'格'),amount:n('下行数量',4,1340,'件',1),free:n('地面可接收',64,1728,'件'),power:n('卸货仓储能',16384,100000,'EU'),event:pick('运单事件',['待提货','轨道已提货','已着陆','已签收','已回收'])},
 presets:[['断电着陆',{event:'已着陆',power:0},2],['重型落点偏移',{ship:'H-40',power:32768},0],['地面少一件容量',{event:'已着陆',free:3},2]],
 stats:s=>[['卸货耗电',unloadCost(s)+' EU'],['电力缺口',Math.max(0,unloadCost(s)-s.power)+' EU'],['签收量',(['已签收','已回收'].includes(s.event)?s.amount:0)+' 件'],['回执',s.event]],
 steps:[
 ['轨道提货',s=>dockErr(s)|| (s.amount>cap(s)?'单批最多 '+cap(s)+' 件':s.event!=='待提货'?'本单已执行过提货':''),s=>{s.event='轨道已提货';return 'picked_up · 已选定地面回收坞'}],
 ['落地',s=>s.event!=='轨道已提货'?'先完成轨道提货':dockErr(s),s=>{s.event='已着陆';return 'landed · 地面仍未收到实物'}],
 ['供电卸货',s=>s.event!=='已着陆'?'请先落地':dockErr(s)||(s.free<s.amount?'地面总线放不下整批货物':s.power<unloadCost(s)?'等待卸货仓补电，货物留在舱内':''),s=>{s.power-=unloadCost(s);s.free-=s.amount;s.event='已签收';return 'signed · 入库 '+s.amount+' 件'}],
 ['回收返回舱',s=>s.event!=='已签收'?'等待实物签收':'',s=>{s.event='已回收';return 'recovered · 返回舱可进入翻修流程'}]],
 actions:[['补足卸货电量',ready,s=>{s.power=Math.max(s.power,unloadCost(s));return '供电就绪'}],['校准落点',ready,s=>{s.depth=heavy(s)?7:5;s.bus=1;return '已按型号对齐接收端和落点'}]]
});

const meLink=s=>!s.facing?'接口正面须贴住同主人的公开总线':!s.power?'恢复 ME 网络供电':!s.channels?'给接口分配一个可用频道':s.same?'两端连在同一 ME 网络，调度会跳过该货源':'';
add({
 id:'me-bus',title:'AE2 标签货运接口',intro:'让 ME 网络补足发货缓冲区的缺口，检查频道占用、筛选冲突和同网回流。',
 source:[routeDoc,forge+'freight/FreightAe2.java',freight],note:'只模拟默认频道规则下的单一物品、公开发货总线与固定订单。网络电量和可抽取数视为给定值。每次接口抽取最多 128 件，多次抽取合并到补货步骤。',
 fields:{facing:['接口朝向与归属正确',true],power:['ME 网络有电',true],channels:n('接口可用频道',1,32),same:['两端同一 ME 网络',false],filter:['物料通过双重筛选',true],stock:n('ME 可抽取',160,10000,'件'),buffer:n('总线已有',10,1728,'件'),hold:n('发货端保留',8,1728,'件'),order:n('固定运单',64,290,'件',1),loaded:n('已装船',0,290,'件')},
 presets:[['频道耗尽',{channels:0},0],['同网回流',{same:true},0],['保留量过大',{hold:150},1],['筛选不匹配',{filter:false},1]],
 stats:s=>[['接口',meLink(s)?'不可用':'在线'],['可发数量',Math.max(0,s.buffer+(!meLink(s)&&s.filter?s.stock:0)-s.hold)+' 件'],['需从 ME 补入',Math.max(0,s.order-s.buffer)+' 件'],['已装船',s.loaded+' 件']],
 steps:[['连接 ME',meLink,()=> '接口在线，线缆连接侧面或背面'],
 ['检查备货',s=>meLink(s)|| (!s.filter?'核对航线筛选和接口物料':s.stock+s.buffer-s.hold<s.order?'总量扣除保留数后不足一单，请补货或调低保留量':''),s=>'扣除保留量后可发 '+(s.stock+s.buffer-s.hold)+' 件'],
 ['补入总线',s=>meLink(s)||(!s.filter?'调整物料筛选':s.stock+s.buffer-s.hold<s.order?'扣除保留量后库存不足':''),s=>{const x=Math.max(0,s.order-s.buffer);s.stock-=x;s.buffer+=x;return '从 ME 抽取 '+x+' 件，至少 '+Math.ceil(x/128)+' 次，总线现有 '+s.buffer+' 件'}],
 ['交给承运船',s=>meLink(s)||(s.loaded?'本单已装船':!s.filter||s.buffer<s.order||s.stock+s.buffer-s.hold<s.order?'检查筛选、总线实物和保留量':''),s=>{s.buffer-=s.order;s.loaded=s.order;return '已装船 '+s.loaded+' 件，等待目的端签收'}]],
 actions:[['重新接线',ready,s=>{s.facing=true;s.channels=Math.max(1,s.channels);s.same=false;return '已对齐朝向，使用独立网络和可用频道'}]]
});

const lineRange=s=>s.mode==='绝缘线'?24:64;
const signalFault=s=>!s.power?'给遥测中心与信号交换站供电':!s.bound?'用绑定器从同一中心连接各设备':s.mode==='IV 无线'&&!s.local?'无线只支持同维度':s.mode==='绝缘线'&&s.ends>4?'每端最多接四个线头，增加陶瓷中继':s.length>lineRange(s)?'单段上限 '+lineRange(s)+' 格，在中间加已连接的中继':s.dual?'同一连接只留一块执行板':'';
const outlet=s=>signalFault(s)?'关闭':s.gate;
add({
 id:'pipe-signal',title:'GT 管线与信号分流',intro:'切换两个物品出口，观察断电、信号距离和双执行板如何影响实际计量。',
 source:['docs/49-pipe-automation-design.md'],note:'参考 EV 车间两次各四件的分流。用最长一跳表示连通路径，忽略真实管网延迟。信号失效时有效出口关闭。计数只记录终端收到的实物。',
 fields:{mode:pick('信号路径',['绝缘线','IV 无线']),length:n('最长一跳',20,128,'格'),ends:n('单端线头数',3,8,'个',1),power:['中心和交换站供电',true],bound:['各端绑定同一中心',true],local:['设备在同维度',true],dual:['同一接头两块执行板',false],red:['红石启动输入',true],gate:pick('出口指令',['关闭','A','B']),input:n('待分流层板',8,4096,'件'),a:n('A 箱累计',0,4096,'件'),b:n('B 箱累计',0,4096,'件')},
 presets:[['有线超过一格',{length:25},0],['无线越界',{mode:'IV 无线',length:65},0],['双板冲突',{dual:true},0],['A 线突然掉电',{gate:'A',power:false},1]],
 stats:s=>[['最远一跳',lineRange(s)+' 格'],['有效出口',outlet(s)],['生产箱 A',s.a+' 件'],['质检箱 B',s.b+' 件']],
 steps:[
 ['红石启动',s=>signalFault(s)||(!s.red?'接通红石启动输入':''),s=>{s.gate='A';return '关闭 B，开启 A'}],
 ['送往生产箱',s=>signalFault(s)||(s.gate!=='A'?'重新开启 A 出口':s.input<4||s.a>4092?'补足四件原料并清理 A 箱':''),s=>{s.input-=4;s.a+=4;s.gate='B';return 'A 实收 4 件。关闭 A 后切换至 B'}],
 ['送往质检箱',s=>signalFault(s)||(s.gate!=='B'?'重新开启 B 出口':s.input<4||s.b>4092?'补足四件原料并清理 B 箱':''),s=>{s.input-=4;s.b+=4;s.gate='关闭';return 'B 实收 4 件，关闭出口并点亮完成灯'}]],
 actions:[['增加中继',s=>s.length<=1?'当前距离无需中继':'',s=>{s.length=Math.ceil(s.length/2);s.ends=Math.min(4,s.ends);return '中点接入同中心中继，复查最长一跳'}],['模拟停电',ready,s=>{s.power=false;s.gate='关闭';return '出口关闭，恢复供电后需重新发出指令'}]]
});

const centerErr=s=>!s.online?'恢复中心和飞控、物流扩展的绑定及供电':!s.published?'保存草稿后还需发布':'';
const matchErr=s=>!s.wired?'各等待节点须连接对应发单节点的运单编号':'';
add({
 id:'workflow',title:'遥测工作流与热控板',intro:'单步演练一张生产工作流。从地面发出两块层压板，在轨道加工四块热控板，再送回地面。',
 source:['docs/43-telemetry-workflows.md','docs/49-pipe-automation-design.md','docs/45-workflow-machine-coverage.md',freight],note:'演练一张固定工作流。A 和 B 代表两笔不同运单。轨道加工由真实产线完成，此处用配方模拟。自动补货已关闭，站点票据和发射设施可用。',
 fields:{online:['中心及扩展在线',true],published:['工作流已发布',true],wired:['两个等待节点各接本单编号',true],two:['已分别绑定上下行',true],pipes:['管道与 IV 装配舱就绪',true],
 earth:n('地面层压板',4,1728,'块'),input:n('轨道层压板',0,1728,'块'),cu:n('轨道铜板',4,1728,'块'),al:n('轨道铝板',4,1728,'块'),out:n('轨道热控板',0,1728,'块'),result:n('地面热控板',0,1728,'块'),
 order:pick('当前运单',['未发单','A 上行','A 签收','B 下行','B 结单']),eu:n('地面回收坞',8192,100000,'EU')},
 presets:[['只有草稿',{published:false},0],['等待错单',{order:'A 上行',earth:2,wired:false},2],['缺一块铜板',{order:'A 签收',earth:2,input:2,cu:3},3],['返航坞断电',{order:'B 下行',earth:2,cu:0,al:0,eu:0},5]],
 stats:s=>[['运单',s.order],['可加工',Math.min(Math.floor(s.input/2),Math.floor(s.cu/4),Math.floor(s.al/4))+' 批'],['站内热控板',s.out+' 块'],['地面热控板',s.result+' 块']],
 steps:[
 ['手动触发',centerErr,()=> '触发已发布的版本，后续草稿不影响这次运行'],
 ['发上行单 A',s=>centerErr(s)||(!s.two?'先登记两条独立航线':s.order!=='未发单'?'已有运单，请检查运行状态':s.earth<2?'地面至少要有 2 块层压板':''),s=>{s.earth-=2;s.order='A 上行';return 'A 已预留两块层压板'}],
 ['等待 A 签收',s=>matchErr(s)||(s.order!=='A 上行'?'等待 A 发出':s.input>1726?'清空轨道接收仓':''),s=>{s.input+=2;s.order='A 签收';return 'A 签收 2 块，交给轨道管线'}],
 ['轨道加工',s=>!s.pipes?'接通实体 GT 管线和装配舱':s.input<2||s.cu<4||s.al<4?'每批需要层压板 2、铜板 4、铝板 4':s.out>1724?'清理装配舱输出':'',s=>{s.input-=2;s.cu-=4;s.al-=4;s.out+=4;return '装配舱实际产出 4 块热控板'}],
 ['等待库存并发 B',s=>centerErr(s)||(!s.two?'补绑下行航线':s.order!=='A 签收'?'确认 A 已签收且 B 没有重复发出':s.out<4?'继续等待站内库存达到 4 块':''),s=>{s.order='B 下行';s.out-=4;return '下行 B 取走 4 块热控板'}],
 ['等待 B 结单',s=>matchErr(s)||(s.order!=='B 下行'?'等待 B 发出':s.eu<8192?'回收坞供电不足，着陆后仍在等候':s.result>1724?'清理地面收货仓':''),s=>{s.result+=4;s.eu-=8192;s.order='B 结单';return 'B 完成卸货和回收，地面增加 4 块热控板'}]],
 actions:[['发布草稿',s=>!s.online?'先恢复中心在线':'',s=>{s.published=true;return '已发布，可手动触发'}],['修正编号连线',ready,s=>{s.wired=true;return '演练已更新。游戏中修改草稿后需重新发布运行'}]]
});

const panelArea=s=>s.w*s.h,px=s=>panelArea(s)*Number(s.res)**2;
const panelErr=s=>!s.same?'面板应为同类、同朝向、同一玩家放置':Math.max(s.w,s.h)>32?'最长边只允许 32 格':panelArea(s)>256?'总面积不能超过 256 格':'';
const pixelErr=s=>Math.max(s.w,s.h)*Number(s.res)>4096||px(s)>4194304?'将每格分辨率调低，最长边 4096 像素且总像素不超过 4,194,304':'';
const viewErr=s=>!s.access?'板主和观看者都需有查看权':!s.loaded?'中心区块未加载，白板无法代为加载':!s.online?'检查中心结构和供电':'';
add({
 id:'telemetry-board',title:'遥测终端与数字白板',intro:'计算拼板尺寸与画布上限，再用遥测中心测试权限、断线和短期采样。',
 source:['docs/55-engineering-whiteboard.md','docs/43-telemetry-workflows.md'],note:'模拟数字白板的保存和只读遥测。样本数按每秒一次估算，本机最多保留 60 个，不持久化曲线。Pad 与白板都依赖中心在线。',
 fields:{w:n('面板宽度',6,40,'格',1),h:n('面板高度',3,40,'格',1),res:pick('每格像素',['64','128','256','512'],'256'),same:['同类、同向、同主人',true],edits:['放置者拥有建造权',true],elements:n('画布元素',18,120,'个'),online:['遥测中心成型且有电',true],loaded:['中心区块已加载',true],access:['板主和访客可查看',true],seconds:n('观察时长',80,300,'秒'),samples:n('本机保留样本',0,60,'个')},
 presets:[['画布超限',{w:16,h:8,res:'256'},1],['总面积过大',{w:17,h:16},0],['中心区块卸载',{loaded:false},2],['访客无权',{access:false},2]],
 stats:s=>[['面板',panelArea(s)+' 格'],['画布',s.w*s.res+' × '+s.h*s.res],['链路',viewErr(s)?'失联':'在线'],['采样',s.samples+' / 60']],
 steps:[['选取对角',panelErr,s=>'一分钟内选取两角，共 '+panelArea(s)+' 块面板'],
 ['保存图文',s=>panelErr(s)||pixelErr(s)||(!s.edits?'由有建造权的放置者保存':s.elements>96?'单板最多放置 96 个元素':''),s=>'已保存 '+px(s).toLocaleString('zh-CN')+' 像素画布'],
 ['绑定遥测',viewErr,()=> '已绑定同一座遥测中心，可以读取站点和货运数据'],
 ['观察采样',s=>viewErr(s)||(!s.seconds?'请至少观察 1 秒':''),s=>{s.samples=Math.min(60,s.samples+s.seconds);return '保留最近 '+s.samples+' 个读数，过期样本已滚出'}]],
 actions:[['自动适配像素',panelErr,s=>{s.res=['512','256','128','64'].find(res=>!pixelErr({...s,res}));return '适合当前尺寸的最高分辨率为每格 '+s.res+' 像素'}],['离开面板',ready,s=>{s.samples=0;return '已清空本地采样，静态图文仍保留'}]]
});

// 船坞型号、尺寸、耗电、三段时长、框架与补给清单。
const hulls={
 '卫星探测器':['EV 装配架','15×9×21',1920,[240,360,120],12,'钛','2 EV 电路、1 EV 传感器、2 PBI 板','氮',1000],
 '载人穿梭艇':['IV 发射港','25×15×35',7680,[480,600,240],24,'钨钢','4 IV 电路、2 IV 马达、4 PBI 板','氩',4000],
 '月面着陆器':['IV 发射港','25×15×35',7680,[480,720,240],24,'HSS-G','4 IV 电路、2 IV 泵、4 PBI 板','火箭燃料',5000],
 '长途货船':['LuV 干船坞','41×25×65',30720,[960,1200,480],48,'HSSE','8 LuV 电路、4 LuV 马达、8 PBI 板','氙',12000]
};
const yard=s=>hulls[s.hull],stageEU=(s,i)=>yard(s)[2]*yard(s)[3][i];
const yardErr=(s,i)=>s.bay!==yard(s)[0]?'此船需要 '+yard(s)[0]:!s.ready?'恢复站区、权限与船坞成型状态':s.phase!==i?'请先完成相应前置工段，或设置已完工段数':s.energy<stageEU(s,i)?'本段还需 '+(stageEU(s,i)-s.energy)+' EU':'';
function finish(s,i){s.phase++;s.energy-=stageEU(s,i);return '用时 '+(yard(s)[3][i]/20)+' 秒，扣除 '+stageEU(s,i)+' EU'}
add({
 id:'shipyard',title:'轨道船坞与造船',intro:'为四种船体匹配设施，核算框架、系统、补给三段的用料、工时与能耗，检查离坞通道。',
 source:[shipyardDoc,common+'shipyard/OrbitalShipyardTier.java',forge+'shipyard/OrbitalShipyardMachine.java'],note:'依次结算完整工段，默认同级仓口、连续满速供电。实机逐刻扣电，断电可续建。系统段以成套物料计，按 20 刻每秒估时。',
 fields:{hull:pick('船体',Object.keys(hulls),'载人穿梭艇'),bay:pick('建造设施',['EV 装配架','IV 发射港','LuV 干船坞'],'IV 发射港'),ready:['站区、工程权和结构有效',true],energy:n('可供总电量',12000000,200000000,'EU'),plate:n('对应框架板材',24,128,'块'),tin:n('焊锡合金',288,1500,'mB'),systems:n('对应系统段材料',1,4,'套'),fluid:n('对应工质',4000,20000,'mB'),oxygen:n('氧',1000,6000,'mB'),clear:n('坞外连续净空',6,20,'格'),phase:n('已完工段',0,3,'段'),served:['船体已服役',false]},
 presets:[['货船错用发射港',{hull:'长途货船'},0],['补给缺氧',{phase:2,oxygen:999},2],['出口只剩五格',{phase:3,clear:5},3]],
 stats:s=>[['设施',yard(s)[0]],['宽×高×长',yard(s)[1]],['全程耗电',yard(s)[2]*yard(s)[3].reduce((a,b)=>a+b)+' EU'],['建造及离坞',yard(s)[3].reduce((a,b)=>a+b)/20+8+' 秒']],
 steps:[
 ['装配框架',s=>yardErr(s,0)||(s.plate<yard(s)[4]||s.tin<yard(s)[4]*12?'需 '+yard(s)[4]+' 块'+yard(s)[5]+'板和 '+yard(s)[4]*12+' mB 焊锡合金':''),s=>{s.plate-=yard(s)[4];s.tin-=yard(s)[4]*12;return '已装配 '+yard(s)[5]+' 框架。'+finish(s,0)}],
 ['安装系统',s=>yardErr(s,1)||(!s.systems?'准备 '+yard(s)[6]:''),s=>{s.systems--;return yard(s)[6]+'。'+finish(s,1)}],
 ['注入补给',s=>yardErr(s,2)||(s.fluid<yard(s)[8]||s.oxygen<yard(s)[4]*500/12?'需 '+yard(s)[8]+' mB '+yard(s)[7]+'与 '+yard(s)[4]*500/12+' mB 氧':''),s=>{s.fluid-=yard(s)[8];s.oxygen-=yard(s)[4]*500/12;return '已注入'+yard(s)[7]+'与氧。'+finish(s,2)}],
 ['离坞登记',s=>!s.ready||s.phase!==3||s.bay!==yard(s)[0]?'核对船坞并完成三个工段':s.served?'该船已离坞':s.clear<6?'清除出口后六格内的人员和障碍物':'',s=>{s.served=true;return s.hull+' 经过 8 秒离坞，已登记服役'}]],
 actions:[['按船型备齐材料',s=>s.phase>0?'已开工，请直接调整剩余段的物料':'',s=>{const [bay,,power,times,plate,,,,fluid]=yard(s);Object.assign(s,{bay,plate,tin:plate*12,systems:1,fluid,oxygen:plate*500/12,energy:power*times.reduce((a,b)=>a+b)});return '已按 '+s.hull+' 全船清单补齐材料与电力'}]]
});

const shipCost=(s,h=false)=>{const eu=h?160000:32000,fuel=h?1000:240;return s.lift?[eu*6,0,0]:[eu,fuel,fuel*18/10]};
const fuelCheck=(s,h=false)=>{const [eu,fuel,lox]=shipCost(s,h);return s.eu<eu+16000?'发出后还需保留 16,000 EU，差 '+(eu+16000-s.eu)+' EU':s.fuel<fuel?'补至 '+fuel+' mB 燃料':s.lox<lox?'补至 '+lox+' mB 液氧':''};
const payShip=(s,h=false)=>{const [eu,fuel,lox]=shipCost(s,h);s.eu-=eu;s.fuel-=fuel;s.lox-=lox;return '扣除 '+eu+' EU、燃料 '+fuel+' mB、液氧 '+lox+' mB'};
const supplies=()=>({eu:n('始发站储能',200000,5000000,'EU'),fuel:n('燃料',1200,10000,'mB'),lox:n('液氧',2000,18000,'mB')});
const topOff=(s,h=false)=>{const [eu,fuel,lox]=shipCost(s,h);s.eu=Math.max(s.eu,eu+16000);s.fuel=Math.max(s.fuel,fuel);s.lox=Math.max(s.lox,lox);return '已补足本次出发用量和保底电量'};
const ferryErr=s=>s.dist>=14?'进入距候车点小于 14 格的区域':!s.access?'恢复两站权限和加压候车区':s.lift&&s.dest!=='地球'?'梯顶只连接地球轨道站':!s.lift&&!s.ship?'任一端须有一艘在役 IV 穿梭艇':!s.ports?'两端须同时留出 P1 泊位':fuelCheck(s);
const duration={'地球':60,'月球':120,'火星':300,'木星':480,'土星':660,'比邻星 b':900};
add({
 id:'shuttle',title:'站际载人接驳',intro:'预约两端 P1，比较从普通空间站或梯顶出发的电力和燃料开销，排查候车与进近条件。',
 source:[shipyardDoc,common+'freight/FerryFlight.java',forge+'freight/LiftPassengerShuttle.java',forge+'freight/OrbitalFreight.java',transit],note:'从地球轨道单人单程常规推进，目的站有电且可接待。每次预约锁住两端 P1，常规航时不含候车。梯顶使用电力接驳。',
 fields:{lift:['从梯顶出发',false],dest:pick('目的站所在天体',Object.keys(duration),'月球'),dist:n('距候车点',5,40,'格'),access:['站点授权且候车区加压',true],ship:['任一站有在役穿梭艇',true],ports:['两端 P1 可用',true],clear:['两端垂直航道畅通',true],...supplies(),state:pick('行程',['候车','已预约','飞行中','已到站'])},
 presets:[['刚好 14 格',{dist:14},0],['保底电量差 1 EU',{eu:47999},0],['梯顶尝试直达月球',{lift:true},0],['垂直通道堵塞',{state:'已预约',clear:false},1]],
 stats:s=>[['单程耗电',shipCost(s)[0]+' EU'],['出发最低储能',shipCost(s)[0]+16000+' EU'],['参考航时',s.lift&&s.dest!=='地球'?'不可达':duration[s.dest]+' 秒'],['行程',s.state]],
 steps:[
 ['预约两端',s=>s.state!=='候车'?'已有行程':ferryErr(s),s=>{s.state='已预约';return '已预约两站 P1，单次乘坐一人'}],
 ['垂直离港',s=>s.state!=='已预约'?'先预约接驳艇':ferryErr(s)||(!s.clear?'清空两端垂直通道':''),s=>{s.state='飞行中';return payShip(s)}],
 ['进近落客',s=>s.state!=='飞行中'?'请先起飞':!s.clear||!s.access?'恢复目的站授权、可呼吸区域与安全落点':'',s=>{s.state='已到站';return '到达'+s.dest+'轨道站，释放两端泊位'}]],
 actions:[['补足出发物资',ready,s=>topOff(s)],['取消预约',s=>s.state!=='已预约'?'只可取消未离港的预约':'',s=>{s.state='候车';return '原预约已释放'}]]
});

const bargeMax=s=>(s.ring==='H1'?1340:290)*(s.kind==='流体'?10:1);
const bargeErr=s=>!s.earth?'两端均须在稳定地球轨道':!s.auth?'请收货方登记、发货方确认物料并签发、收货方复核':s.ring==='H1'&&!s.heavyRing?'两端都要有成型的 3×3 钨钢重型环':!s.online?'恢复两端电力并预留同级泊位':s.amount>bargeMax(s)?'超过短驳上限，调整批次或改用重型泊位':'';
add({
 id:'short-haul',title:'同轨货运短驳',intro:'两座地球轨道站签发单向许可，选择 F1 或 H1，模拟跨站部分签收与余货退回。',
 source:[routeDoc,forge+'freight/OrbitalFreight.java',freight,cargo],note:'两端均为普通 S-0。装载后若接收端容量减少，只结算实际入库量。此处跳过等待期，直接检查退货。反方向需重新签发。',
 fields:{ring:pick('泊位',['F1','H1']),kind:material(),amount:n('实发数量',200,16000,'',1),earth:['两站稳定绕地球',true],auth:['双方已按物料签发许可',true],heavyRing:['两端已装重型环',true],online:['两端供电且泊位可用',true],...supplies(),room:n('抵达后接收容量',300,16000),back:n('发货端退货容量',300,16000),aboard:n('船上余货',0,16000),signed:n('实际签收',0,16000)},
 presets:[['重型环缺失',{ring:'H1',heavyRing:false},0],['短驳误用电梯容量',{kind:'流体',amount:8000},0],['两站均满仓',{room:0,back:0,aboard:200},3]],
 stats:s=>[['每趟上限',bargeMax(s)+unit(s)],['往返耗电',shipCost(s,s.ring==='H1')[0]+' EU'],['实收',s.signed+unit(s)],['船上',s.aboard+unit(s)]],
 steps:[
 ['复核短驳许可',bargeErr,s=>'两端已预订 '+s.ring+' 泊位'],
 ['装货出港',s=>bargeErr(s)||(s.aboard||s.signed?'先结清已有运单':fuelCheck(s,s.ring==='H1')),s=>{s.aboard=s.amount;return payShip(s,s.ring==='H1')}],
 ['按容量卸货',s=>!s.aboard?'先装货':s.signed+s.aboard>16000?'核对运单数量':'',s=>{const x=s.auth&&s.online?Math.min(s.room,s.aboard):0;s.aboard-=x;s.signed+=x;s.room-=x;return '实收 '+x+unit(s)+'，余货 '+s.aboard+unit(s)+' 随船返还'}],
 ['退回并结单',s=>s.aboard>s.back?'发货仓已满，退货保留在账本':s.signed+s.aboard!==s.amount?'实收加船上余货必须等于发出数':'',s=>{const x=s.aboard;s.back-=x;s.aboard=0;return '退回 '+x+unit(s)+'，最终签收 '+s.signed+unit(s)}]],
 actions:[['补足往返物资',ready,s=>topOff(s,s.ring==='H1')]]
});

// 移植 TransitPlan 的地球出发航时与计费窗口。航行日长 12,000 游戏刻。
const drives=['常规','IV 裂变 I','LuV 裂变 II','ZPM 聚变 I','UV 聚变 II','UHV 曲率'];
const mars=[28.992,26.4409,25.012,22.3241,19.7312,16.923,14.1882,11.2463,8.6915,6.6228,5.6506,7.2623,10.4126,14.4038,17.9309,20.3115,20.8009,23.5585,26.5702,30.0899,34.1626,38.711,40.4945,38.5011,35.2059,32.7437];
function journey(s){
 const i=drives.indexOf(s.drive), band=Math.max(0,Object.keys(duration).indexOf(s.dest)-1);
 const ticks=i===5?320:duration[s.dest]*20*(band===0?100:[100,98,90,77,62][i])/100;
 function cost(t){
  if(!i)return 0;
  const phase=(t%312000)/12000, day=Math.floor(phase);
  const m=mars[day]+(mars[(day+1)%26]-mars[day])*(phase-day);
  const window=s.dest==='地球'?0:s.dest==='火星'?Math.min(1,Math.max(0,Math.log(m/5.6506)/Math.log(40.4945/5.6506))):.5-.5*Math.cos(2*Math.PI*phase*(band===0?26:5-band)/26);
  return Math.ceil((i===5?340:80+55*band)*(1+window*.25));
 }
 const fuel=800+Math.floor(ticks/16);
 return {ticks,bank:cost(s.time)+cost(s.time+ticks),eu:160000+ticks*20,fuel,lox:Math.floor(fuel*18/10)};
}
const freightCap=s=>s.kind==='流体'?16000:27*s.stack;
const longFuel=s=>{const q=journey(s);return s.eu<q.eu+16000?'电量含保底至少 '+(q.eu+16000)+' EU':s.fuel<q.fuel||s.lox<q.lox?'补足燃料 '+q.fuel+' mB 和液氧 '+q.lox+' mB':s.bank<q.bank?'动力储备不足，往返需 '+q.bank+' 点':''};
add({
 id:'freighter',title:'行星际货船与航期',intro:'把 LuV 干船坞中的一艘货船绑定到跨星航线，试算出发时刻、动力档位和运量对往返预算的影响。',
 source:['docs/orbital-freighter.md',forge+'freight/InterplanetaryFreight.java',transit,freight],note:'地球母站与另一颗天体之间往返。给出单一物料满槽上限和 20 刻每秒的纯航时。使用航行周期内的出发刻，忽略装卸、排队、区块加载和星历许可。以固定整单到货为目标。',
 fields:{dest:pick('另一端天体',Object.keys(duration).slice(1),'火星'),away:['从远端取货',true],drive:pick('货船引擎',drives,drives[2]),time:n('周期内出发刻',120000,311999,'刻'),valid:['货船空闲、授权和端口有效',true],kind:material(),stack:n('每槽可叠物品',64,64,'件',1),amount:n('固定单数量',360,16000,'',1),stock:n('货源数量',500,16000),free:n('目的端余量',500,16000),eu:n('母站储能',800000,5000000,'EU'),fuel:n('燃料',2500,10000,'mB'),lox:n('液氧',4500,18000,'mB'),bank:n('动力储备',1000,4000,'点'),state:pick('航次状态',['待命','已出发','载货抵达','已结单'])},
 presets:[['每槽只能放一件',{stack:1},0],['曲率储备不足',{drive:'UHV 曲率',bank:339},1],['远端已断供',{stock:0,away:true,state:'已出发'},2],['目的站临时满仓',{state:'载货抵达',free:0},3]],
 stats:s=>{const q=journey(s);return [['整船上限',freightCap(s)+unit(s)],['单程飞行',q.ticks/20+' 秒'],['往返储备',q.bank+' 点'],['发船耗电',q.eu+' EU']]},
 steps:[
 ['航线绑定',s=>!s.valid?'在母站干船坞选空闲在役货船，并核对两端授权':s.amount>freightCap(s)?'一趟最多 27 槽物品或 16,000 mB 流体':'',s=>{const q=journey(s);return '发货总线、干船坞、接收总线依次绑定。燃料 '+q.fuel+' mB，液氧 '+q.lox+' mB'}],
 ['支付往返费用',s=>s.state!=='待命'?'航次已启动':!s.valid||s.amount>freightCap(s)?'复查航线与批量':s.stock<s.amount||s.free<s.amount?'预检货源不足或接收端容量不够':longFuel(s),s=>{const q=journey(s);s.eu-=q.eu;s.fuel-=q.fuel;s.lox-=q.lox;s.bank-=q.bank;s.state='已出发';if(!s.away)s.stock-=s.amount;return s.away?'空船前往'+s.dest+'提货':'母站已装货，飞往'+s.dest}],
 ['跨星运输',s=>s.state!=='已出发'?'先支付本航次费用':!s.valid?'恢复端口和许可':s.away&&s.stock<s.amount?'远端库存不足，等待补货':'',s=>{if(s.away)s.stock-=s.amount;s.state='载货抵达';return s.away?'远端已装船，载货返回母站':'已抵达远端接收口'}],
 ['卸货与回港',s=>s.state!=='载货抵达'?'等待本航次载货抵达':!s.valid||s.free<s.amount?'恢复接收端，实机可部分签收并退回余货':'',s=>{s.free-=s.amount;s.state='已结单';return '已签收 '+s.amount+unit(s)+'。往返飞行共 '+journey(s).ticks*2+' 刻，另计装卸'}]],
 actions:[['下一航行日',s=>s.state!=='待命'?'已出发，航期锁定':'',s=>{s.time=(s.time+12000)%312000;return '已调至下一航行日，重算相位费用'}],['备齐本航次物资',ready,s=>{const q=journey(s);for(const k of ['fuel','lox','bank','eu'])s[k]=Math.max(s[k],q[k]+(k==='eu'?16000:0));return '始发站已准备往返费用与保底电量'}]]
});

const grade=s=>drives.indexOf(s.engine),draw=s=>[0,7680,30720,122880,491520,1966080][grade(s)],flow=s=>[0,16000,24000,12000,16000,8000][grade(s)],service=s=>100+60*grade(s);
const driveCheck=s=>s.target==='空间站'&&grade(s)>3?'站用最高 ZPM，UV 与 UHV 只能装在船上':!s.idle?'先结束订单和补给、清空泊位交接并回正姿态':grade(s)<drives.indexOf(s.current)?'只允许升级，不能降档':'';
const feedErr=s=>driveCheck(s)|| (s.engine!==s.current?'先安装选定引擎':s.completed?'本批还在等待出料':s.bank>3000?'满批会超过 4,000 点储备':!s.boxes?'备好对应能源盒':s.volume<flow(s)?'工质不足，需要 '+flow(s)+' mB':s.power<draw(s)?'供电须达到 '+draw(s)+' EU/t':'');
add({
 id:'propulsion',title:'轨道动力舱与换装',intro:'为母站、穿梭艇或货船升级引擎，观察旧储备清零、单批补给费用和废盒堵塞。',
 source:['docs/orbital-propulsion.md',forge+'shipyard/DriveBayMachine.java',transit],note:'同一档位按检查现有引擎处理。工质和能源盒按目标等级自动匹配种类。满功率完成一批后，只有废盒能排出才入账。',
 fields:{target:pick('维护对象',['穿梭艇','货船','空间站']),current:pick('当前引擎',drives,drives[1]),engine:pick('目标档位',drives.slice(1),drives[2]),idle:['空闲、回正且可维护',true],bank:n('现有储备',800,4000,'点'),power:n('可用功率',30720,2000000,'EU/t'),volume:n('工质库存',24000,100000,'mB'),boxes:n('匹配能源盒',2,20,'盒'),space:n('废盒出口余量',4,20,'盒'),completed:['有已完工的待结算批次',false]},
 presets:[['母站误装曲率',{target:'空间站',engine:drives[5]},0],['有电但缺氢',{current:drives[2],volume:23000},1],['输出被堵',{space:0,completed:true,current:drives[2]},2],['储备接近满额',{bank:3001,current:drives[2]},1]],
 stats:s=>[['工质', (grade(s)===5?'氦 ':'氢 ')+flow(s)+' mB'],['单批能耗',draw(s)*service(s)+' EU'],['满功率工时',service(s)/20+' 秒'],['动力储备',s.bank+' / 4000']],
 steps:[
 ['核对并换装',s=>driveCheck(s)||(s.completed?'先结清已完成批次':''),s=>{if(s.current===s.engine)return '保留现有引擎与储备';s.current=s.engine;s.bank=0;return '已换装，旧储备清零'}],
 ['执行一批补给',feedErr,s=>{s.boxes--;s.volume-=flow(s);s.completed=true;return '耗用一盒和 '+flow(s)+' mB 工质，等待排出废盒'}],
 ['结算储备',s=>!s.completed?'先完成一批补给':!s.space?'废盒出口已满，清理后可直接结算':s.bank>3000?'本批无法完整入账':'',s=>{s.space--;s.completed=false;s.bank+=1000;return '排出一个废盒，增加 1,000 点储备'}]],
 actions:[['腾出一个出口位',s=>s.space>=20?'出口已清空':'',s=>{s.space++;return '废盒出口增加一格容量'}],['补齐工质与功率',ready,s=>{s.power=Math.max(s.power,draw(s));s.volume=Math.max(s.volume,flow(s));s.boxes=Math.max(1,s.boxes);return '已配齐一批补给条件'}]]
});

const collectErr=s=>!s.access||s.dist>8?'需有货权的存活玩家站在核心 8 格内':!s.buffer?'当前清单没有待领物品':!s.space?'请先腾出玩家背包':'';
const collect=s=>{const q=Math.min(s.buffer,s.space);s.buffer-=q;s.space-=q;if(!s.buffer)s.waiting=Math.max(0,s.waiting-1);return '已领取 '+q+' 件，清单剩余 '+s.buffer+' 件'};
add({
 id:'s50',title:'S-50 超重型补给',intro:'在 LP-4 发出无人补给，检查 H1 接货、站仓清单上限、玩家领取距离和背包分批入库。',
 source:['docs/50-launch-production-readiness.md',forge+'rocket/S50Supply.java',common+'rocket/S50SupplyReceipts.java',common+'rocket/S50SupplyStorage.java'],note:'跟踪一笔物品清单，假定它位于领取队首。签收后缓存在站点，游戏内由玩家在核心旁执行 /ia s50 collect。未签收货物随船返航，电梯施工单另行登记。',
 fields:{pad:['地面发射场、登记者和加注有效',true],kind:material(),earth:['目标为可用的地球轨道 S-0',true],access:['拥有本站货权',true],ring:['H1 成型并可预约',true],waiting:n('站内待领清单',0,16,'单'),loaded:n('随船物品',64,1728,'件'),buffer:n('本单待领取',0,1728,'件'),space:n('背包可收数量',128,2304,'件'),dist:n('距站点核心',4,32,'格'),stage:pick('任务状态',['待发','抵达','已签收','已返场','退货返场'])},
 presets:[['第十七笔清单',{waiting:16},0],['重型环掉线',{ring:false,stage:'抵达'},1],['距核心九格',{dist:9,stage:'已返场',buffer:64,loaded:0,waiting:1},3],['背包已满',{space:0,stage:'已返场',buffer:64,loaded:0,waiting:1},3]],
 stats:s=>[['清单占用',s.waiting+' / 16'],['随船',s.loaded+' 件'],['站仓待领',s.buffer+' 件'],['可领',(!collectErr(s)?Math.min(s.buffer,s.space):0)+' 件']],
 steps:[
 ['发出补给',s=>s.stage!=='待发'||!s.pad?'检查发射场与任务状态':s.kind!=='物品'||!s.loaded?'仅接受已装入的物品':!s.earth||!s.access?'核对目标站与货运权限':s.waiting>=16?'先清理至少一笔待领清单':'',s=>{s.stage='抵达';return '补给船抵达 H1 进场点'}],
 ['H1 签收',s=>s.stage==='退货返场'?'':s.stage!=='抵达'||!s.loaded||s.buffer?'核对船上货物与原清单':!s.earth||!s.access||!s.ring||s.waiting>=16?'复核地球站、货权、空闲 H1 和清单容量，可选择退货':'',s=>{if(s.stage==='退货返场')return '未签收，按退货处理';s.buffer=s.loaded;s.loaded=0;s.waiting++;s.stage='已签收';return '签收记录已生成，物品移至站点缓冲区'}],
 ['返场回收',s=>!['已签收','退货返场'].includes(s.stage)?'先完成签收或退货':'',s=>{if(s.stage==='退货返场')return '补给随船回到地面';s.stage='已返场';return '已按原飞船编号完成地面回收'}],
 ['玩家领取',s=>s.stage==='退货返场'?'':collectErr(s),s=>s.stage==='退货返场'?'站仓无新增物品，本单退货完结':collect(s)]],
 actions:[['清空背包',ready,s=>{s.space=2304;return '演练背包按 36 槽、每槽 64 件估算'}],['继续领取',collectErr,collect],['携货退回地面',s=>s.stage!=='抵达'?'仅限未签收的抵达航班':'',s=>{s.stage='退货返场';return '未签收物品仍在船上，已返场'}]]
});

const buildErr=s=>!s.registered?'登记同一站主、坐标和型号的重型地面主控':!s.correct?'改用指定的电梯机壳并匹配施工目标':s.dist>4?'靠近施工泊位 4 格内再交付':'';
const buildDelivery=s=>{const x=Math.min(32,s.casings,128-s.total);s.total+=x;s.casings-=x;return '本趟签收 '+x+' 块，余料随船返还。累计 '+s.total+' / 128'};
add({
 id:'elevator-build',title:'重型梯站施工',intro:'把 S-50 指向 UHV 电梯施工目标，检查分批签收、原地重建和施工净空。',
 source:['docs/34-heavy-space-elevator-design.md',forge+'elevator/HeavyElevatorConstruction.java'],note:'Forge 施工支线，默认高阶内容已启用且每趟使用独立航班。机壳库存表示可分配给多趟的合计。演练只判定施工节点，省略逐区块放置。',
 fields:{registered:['地面主控已登记且匹配',true],correct:['施工目标与机壳正确',true],dist:n('距施工泊位',3,16,'格'),casings:n('可用机壳',128,500,'块'),total:n('站点已签收',0,128,'块'),clear:['预定结构内无冲突方块',true],terminal:['轨道主控与货口完整',true],ready:['轨道终端已登记',false]},
 presets:[['第三趟余料不足',{total:64,casings:31},1],['128 块齐料但被占',{total:128,casings:0,clear:false},2],['原主控被拆',{total:96,casings:32,registered:false},0]],
 stats:s=>[['累计交付',s.total+' / 128'],['最少还需',Math.ceil((128-s.total)/32)+' 趟'],['缺少机壳',Math.max(0,128-s.total-s.casings)+' 块'],['梯站',s.ready?'已登记':'待建']],
 steps:[
 ['核对施工目标',buildErr,()=> '已登记重型梯站，按实际装载签收机壳'],
 ['发完剩余批次',s=>s.total===128?'':buildErr(s)||(s.total+s.casings<128?'库存未齐，可先单独发一趟，或补足机壳':''),s=>{const count=Math.ceil((128-s.total)/32);for(let i=0;i<count;i++)buildDelivery(s);return '完成 '+count+' 趟，128 块机壳已齐备'}],
 ['施工压力甲板',s=>s.total<128?'等待累计 128 块机壳':!s.registered?'在原位重建主控':!s.clear?'清理冲突方块后从施工游标继续':'',()=> '压力甲板和附属结构已完成'],
 ['登记轨道终端',s=>!s.registered||s.total<128||!s.clear||!s.terminal?'恢复两端主控、货运接口和施工条件':'',s=>{s.ready=true;return '轨道终端已登记，发车前检查动力井'}]],
 actions:[['单发一趟',s=>buildErr(s)||(s.total>=128?'机壳已齐':!s.casings?'发射前请补货':''),buildDelivery],['原址重建',ready,s=>{s.registered=true;return '主控恢复，保留已签收的 '+s.total+' 块'}]]
});

const isLiftHeavy=s=>s.model==='UHV 重型',isPax=s=>s.kind==='客运';
const liftMax=s=>isPax(s)?(isLiftHeavy(s)?4:2):s.kind==='流体'?(isLiftHeavy(s)?16000:8000):(isLiftHeavy(s)?1340:290);
const liftUnit=s=>isPax(s)?' 人':unit(s),liftSec=s=>isLiftHeavy(s)?53-5*s.grade:25,liftEnergy=s=>isLiftHeavy(s)?16777216:0;
const liftRegen=s=>Math.floor(liftEnergy(s)*(5+5*s.grade)/100);
const liftCheck=s=>!s.paired?'确认两端成型且收货端在实际梯顶':!s.access?'恢复对应客运或货运许可':Boolean(s.lane%2)!==isPax(s)?'奇数车道走客运，偶数车道走货运':s.amount>liftMax(s)?'单舱上限 '+liftMax(s)+liftUnit(s):'';
const liftPaid=s=>s.energy<liftEnergy(s)?'对应动力井还差 '+(liftEnergy(s)-s.energy)+' EU':'';
add({
 id:'elevator',title:'X-60 八车道调度',intro:'选择普通或重型电梯，按奇偶车道调度客货舱，计算空舱调回、动力井电耗与下行回收。',
 source:['docs/54-x60-elevator.md',forge+'elevator/ElevatorTrips.java',routeDoc],note:'按 Forge 1.20.1 车速与重型动力井结算。普通型只核算车道、容量与时间。假定动力井有足够回收空间，计时不含区块交接及排队。',
 fields:{model:pick('电梯型号',['UHV 重型','UV 普通']),grade:n('重型井等级',2,4,'级',1),lane:n('车道编号',1,8,'号',1),kind:pick('任务',['客运','物品','流体']),amount:n('乘客或货物数量',3,16000,'',1),direction:pick('方向',['上行','下行']),remote:['空舱在另一端',false],paired:['终端配对且两端成型',true],access:['对应权限有效',true],energy:n('重型动力井储能',33554432,100000000,'EU'),elapsed:n('累计用时',0,10000,'秒'),state:pick('车道进度',['候车','已发车','已到站'])},
 presets:[['客车排到货道',{lane:2},0],['只够调回空舱',{remote:true,energy:16777216,direction:'下行'},1],['动力井欠一单位',{energy:16777215},2],['普通梯流体超量',{lane:2,kind:'流体',amount:8001,model:'UV 普通'},0]],
 stats:s=>[['单舱上限',liftMax(s)+liftUnit(s)],['单程行驶',liftSec(s)+' 秒'],['重型每程',isLiftHeavy(s)?liftEnergy(s)+' EU':'不适用'],['累计用时',s.elapsed+' 秒']],
 steps:[
 ['选车道',liftCheck,s=>'已选 '+s.lane+' 号车道，目标为本线'+(s.direction==='上行'?'梯顶':'地面站')],
 ['调回空舱',s=>liftCheck(s)||(s.remote&&s.energy<liftEnergy(s)?'空舱也需动力井供电':s.remote&&s.energy<2*liftEnergy(s)-(s.direction==='上行'?liftRegen(s):0)?'调回后不够再发车，可先补电或只调回空舱':s.elapsed>9900?'重置计时后重试':''),s=>s.remote?recall(s):'轿厢已在始发端'],
 ['登舱发车',s=>liftCheck(s)||(s.remote?'空舱尚在另一端':s.state!=='候车'?'已有运行任务':s.elapsed>9900?'请重置计时':liftPaid(s)),s=>{s.energy-=liftEnergy(s);s.state='已发车';if(isPax(s))s.elapsed+=3;return isPax(s)?'登舱倒计时 3 秒，运行中气闸锁定':'货运舱已发出'}],
 ['到站交接',s=>s.state!=='已发车'?'等待发车':!s.paired?'恢复目标端成型':s.elapsed>9950?'请重置计时':'',s=>{const x=s.direction==='下行'?Math.min(100000000-s.energy,liftRegen(s)):0;s.elapsed+=liftSec(s);s.energy+=x;s.state='已到站';return '跨越 8,192 格，到站回收 '+x+' EU'}]],
 actions:[['只调回空舱',s=>!s.remote||s.state!=='候车'?'当前无需调车':s.elapsed>9950?'请重置计时':liftCheck(s)||liftPaid(s),recall],['补足两程',s=>!isLiftHeavy(s)?'普通型无需重型动力井':'',s=>{s.energy=Math.max(s.energy,2*liftEnergy(s));return '井内已备齐两程电量'}]]
});
function recall(s){s.energy-=liftEnergy(s);s.elapsed+=liftSec(s);s.remote=false;const x=s.direction==='上行'?liftRegen(s):0;s.energy+=x;return '空舱已调回，回收 '+x+' EU'}

const vesselCost=s=>500000*Math.min(s.tier,s.drive),maxCells=s=>[0,1536,3072,6144,10240,16384][s.tier];
const vesselErr=s=>!s.valid?'检查 GT 成型、连通船壳、驾驶员和乘员权限':s.cells>maxCells(s)?'超出船体结构上限，请减重或升级框架':s.energy>8000000*s.tier*s.tier?'储能超出当前船级上限':'';
const captureErr=s=>!s.clear?'清除接环、廊桥与进近走廊的障碍':s.offset>120||s.angle>150?'回到对准阶段，位置偏差需 ≤0.12 格、角差 ≤1.5°':s.speed>25||s.spin>15?'请制动至每刻 ≤0.025 格、转速 ≤0.15°':'';
add({
 id:'vessel',title:'实体飞船与回港捕获',intro:'驾驶可搭载 GT 机器的实体飞船往返小行星带，测试返航电量、制动、软捕获与硬锁精度。',
 source:['docs/vessel-docking.md','docs/live-vessels.md',common+'belt/vessel/VesselNavigation.java',common+'belt/vessel/VesselLedger.java',common+'expedition/BeltKinematics.java'],note:'假定从已硬锁的母港出发，单程费用取船级与有效动力的较小值。返航误差为给定测量值，捕获偏差和速度按千分之一格输入。省略连续动力学、碰撞扫描与升降等待。',
 fields:{tier:n('船体等级',1,5,'级',1),drive:n('有效动力等级',1,5,'级',1),cells:n('结构方块数',720,18000,'格',1),valid:['船壳连通、机器及权限有效',true],energy:n('船载储能',1400000,200000000,'EU'),clear:['返航接环与走廊畅通',true],offset:n('对接位置偏差',10,500,'× 0.001 格'),angle:n('对接角差',12,320,'× 0.01°'),speed:n('接近速度',15,100,'× 0.001 格/刻'),spin:n('转速',8,100,'× 0.01°/刻'),stage:pick('航行位置',['母港待飞','主带','返航等待点','软捕获','已硬锁'])},
 presets:[['仅够去程',{energy:500000},0],['接环被占',{clear:false,stage:'返航等待点'},2],['接近过快',{speed:26,stage:'返航等待点'},2],['通过软捕获却无法硬锁',{stage:'软捕获',offset:16,speed:0,spin:0},3]],
 stats:s=>[['结构上限',maxCells(s)+' 格'],['单程耗电',vesselCost(s)+' EU'],['基础单程',[0,150,105,75,50,16][Math.min(s.tier,s.drive)]+' 秒'],['捕获范围',captureErr(s)?'超限':s.offset>15||s.angle>20?'需精调':'姿态合格']],
 steps:[
 ['解锁离港',s=>vesselErr(s)||(s.stage!=='母港待飞'?'请从母港出发':s.energy<2*vesselCost(s)?'须同时备齐往返两程电量，差 '+(2*vesselCost(s)-s.energy)+' EU':''),s=>{s.energy-=vesselCost(s);s.stage='主带';return '到达主带，可自由支配 '+(s.energy-vesselCost(s))+' EU，余量留给返航'}],
 ['制动返航',s=>vesselErr(s)||(s.stage!=='主带'?'从主带申请返航':s.energy<vesselCost(s)?'返航电量不足':''),s=>{s.energy-=vesselCost(s);s.stage='返航等待点';return '已支付返程费用，开始倒靠'}],
 ['软捕获',s=>s.stage!=='返航等待点'?'先抵达等待点':captureErr(s),s=>{s.speed=0;s.spin=0;s.stage='软捕获';return '初步捕获，线速度和角速度已清零'}],
 ['保持并硬锁',s=>s.stage!=='软捕获'?'尚未软捕获':captureErr(s)||(s.offset>15||s.angle>20?'需保持 20 刻，最终偏差 ≤0.015 格、角差 ≤0.2°':''),s=>{s.offset=0;s.angle=0;s.speed=0;s.spin=0;s.stage='已硬锁';return '母港已硬锁，允许接通装卸管线并穿过廊桥'}]],
 actions:[['制动',ready,s=>{s.speed=0;s.spin=0;return '线速度和角速度均已清零'}],['微调对准',s=>!s.clear?'先清理走廊和接环':'',s=>{s.offset=0;s.angle=0;return '回港位置与姿态对齐'}]]
});
})();
