(()=>{
'use strict'
const forge='forge/src/main/java/cn/minerealms/ImmersiveAstra/'
const civil='forge/astra-civilization/src/main/java/cn/minerealms/astracivilization/bandfolk/BandConfig.java'
const band='docs/bandfolk/README.md', thief='docs/npc-venus-thief-guide.md'
const raid='docs/interstellar-raiders.md', plane='docs/space-aircraft.md', vehicles=forge+'frontier/vehicle/'
const arm='armory/common/src/main/java/cn/minerealms/armory/', gear='armory/README.md'
const add=spec=>lab({...spec,group:'文明与战斗'})
const n=(label,v,max,u='',min=0)=>[label,v,min,max,1,u]
const pick=(label,...a)=>[label,a[0],a]
const ok=()=>''
const wages={田手:5,搬运工:5,货郎:8,守箱人:10}
const hire=s=>!s.lord?'领主不在，本村雇佣权失效':!s.right?'先取得本村雇佣权':!s.adult?'选择可招募的成年伙计':s.count>=200?'默认队伍名额已满':s.gems<wages[s.job]?'还差 '+(wages[s.job]-s.gems)+' 枚绿宝石':''
const payCheck=s=>!s.count?'尚未雇到伙计':!s.loaded?'账箱区块未加载，当天跳过结算':''
function pay(s){
  if(s.bank){s.bank--;s.debt=0;return '账箱扣除 1 枚绿宝石，全队结清'}
  s.debt++
  if(s.debt>=3){s.count=0;s.debt=0;return '连续欠薪三天，伙计离队'}
  return '账箱为空，连续欠薪 '+s.debt+' 天'
}
add({
  id:'folk-hire',title:'领主授权与全队发薪',intro:'向领主购买本村雇佣权，选职业招募成年伙计，再观察账箱余额与连续欠薪。',
  source:[civil,band],note:'选装 Astra 文明。采用默认雇金和工资，假设全队经历相同的欠薪记录。个人忠诚、队长交接和跨村雇佣另外结算。',
  fields:{job:pick('目标职业',...Object.keys(wages)),lord:['本村领主健在',true],right:['已获本村雇佣权',false],adult:['成年且可招募',true],gems:n('随身绿宝石',80,999,'枚'),count:n('队内伙计',0,200,'人'),loaded:['账箱区块已加载',true],bank:n('账箱绿宝石',4,999,'枚'),debt:n('连续欠薪',0,2,'天')},
  presets:[['领主已故',{lord:false,right:true}],['只够买权',{gems:64}],['名额用完',{right:true,count:200},1],['账箱卸载',{loaded:false,count:3},2]],
  stats:s=>[['新雇一人开销',wages[s.job]+(s.right&&s.lord?0:64)+' 枚'],['可用名额',200-s.count+' 人'],['全队工资','1 枚 / 天'],['存款可用',s.bank+' 天']],
  steps:[
    ['向领主买权',s=>!s.lord?'领主不在，无法取得雇佣权':!s.right&&s.gems<64?'带上 64 枚绿宝石再来':'',s=>{if(s.right)return '已获授权，无需重复支付';s.gems-=64;s.right=true;return '潜行右击领主，已支付 64 枚绿宝石'}],
    ['招募伙计',hire,s=>{s.count++;s.gems-=wages[s.job];return '招募一名'+s.job+'，支付 '+wages[s.job]+' 枚绿宝石'}],
    ['结算一天',payCheck,pay]
  ],
  actions:[['再结算一天',payCheck,pay],['存入一枚',s=>!s.gems||s.bank===999?'检查随身余额和账箱容量':'',s=>{s.gems--;s.bank++;return '已转入账箱'}]]
})

const area=s=>s.width*s.depth
const mark=s=>!s.authority?'请由队长或管理员派工':!s.outside?'请在村庄领地外标记两个实心地面':s.width>9||s.depth>9?'选区不能超过 9 × 9 格':s.rise>3?'两角高差最多 3 格':s.done+s.blocked>area(s)?'已完成格和障碍格超过选区，请重新核对':''
const task=s=>mark(s)||(!s.working?'将附近受雇伙计设为干活':!s.loaded?'请加载施工地块':'')
const work=s=>Math.min(area(s)-s.done-s.blocked,s.job==='除草'?81:s.stock)
function place(s){const count=work(s);s.done+=count;if(s.job!=='除草')s.stock-=count;return '本轮处理 '+count+' 格，剩余 '+(area(s)-s.done)+' 格'}
const blockKind=s=>s.job==='平台'?'圆石':s.job==='填坡'?'泥土':'无需建材'
add({
  id:'folk-build',title:'账册派工与地形施工',intro:'用箱印圈两个角，安排伙计除草、填坡或铺平台，观察缺料及绕开障碍后的余量。',
  source:[band],note:'选装 Astra 文明。用第一角标高模拟单层作业，每个待填格消耗一块材料，除草不耗材。实机按地形逐格判断。',
  fields:{job:pick('工单','平台','填坡','除草'),width:n('宽度',7,16,'格',1),depth:n('长度',5,16,'格',1),rise:n('对角高差',1,10,'格'),outside:['领地外实心地面',true],authority:['有派工权限',true],working:['附近有干活伙计',true],loaded:['工地已加载',true],stock:n('匹配建材',40,256,'块'),blocked:n('受阻格',0,81,'格'),done:n('已完成',0,81,'格')},
  presets:[['区域超宽',{width:10}],['高差超限',{rise:4}],['留一处路障',{blocked:1}],['只够一半',{stock:17}]],
  stats:s=>[['面积',area(s)+' 格'],['需用',blockKind(s)],['还差建材',s.job==='除草'?'0 块':Math.max(0,area(s)-s.done-s.stock)+' 块'],['进度',s.done+' / '+area(s)]],
  steps:[['标记两角',mark,s=>'按第一角高度，选定 '+area(s)+' 格'],['先做可达格',task,place],['验收',s=>task(s)||(s.blocked?'清除路障后继续施工':s.done!==area(s)?'请补足建材后点继续施工':''),s=>'已完成 '+s.done+' 格'+s.job]],
  actions:[['继续施工',s=>task(s)||(work(s)?'':'没有可施工格，请检查障碍或材料'),place],['移除路障',ok,s=>{s.blocked=0;return '已清理所有受阻格'}]]
})

const factoryCheck=s=>!s.auth?'请让队长或管理员派单，并结束原订单':!s.land?'选城外有权限的 3 × 2 空地':s.pos>6?'请站在目标地面 6 格内':s.box>=32?'每个工位距建材箱必须小于 32 格':''
const materials=['普通漏斗','LV 拉丝机','双股锡电缆','木桶']
const supply=s=>factoryCheck(s)||(!s.worker?'32 格内需要一名干活伙计':!s.ready?'加载工地并确保走道畅通':s.built?'产线已经建好':s.missing!=='无'?'请给建材箱补入标准'+s.missing:'')
add({
  id:'folk-factory',title:'伙计蓝图与拉丝线',intro:'让伙计按蓝图搭建 LV 拉丝线，分别排查建材箱范围、首次取料和完工后的接电。',
  source:['docs/bandfolk/industry.md'],note:'选装 Astra 文明和 GTCEu。把各一件的标准方块合并为整套，假设箱子未上锁。只验证试车前置，省略路径搜索和 GT 机器实际加工。',
  fields:{auth:['有权派工且无其他订单',true],land:['城外 3 × 2 空地',true],pos:n('预览距离',5,12,'格'),box:n('箱至最远工位',30,60,'格'),worker:['32 格内有干活伙计',true],ready:['现场加载且可达',true],missing:pick('短缺部件','无',...materials),built:['已搭建',false],power:['电缆接通 LV 电源',true],circuit:n('编程电路',1,32),ingot:['漏斗已装铜锭',true]},
  presets:[['箱位正好 32 格',{box:32}],['缺电缆',{missing:'双股锡电缆'},1],['已建未接电',{built:true,power:false},2]],
  stats:s=>[['方块清单',s.built?'已安装':s.missing==='无'?'4 / 4':'3 / 4'],['最远工位',s.box+' 格'],['电源',s.power?'已接通':'未接通']],
  steps:[['预览蓝图',factoryCheck,s=>'各需一件 '+materials.join('、')],['备料搭建',supply,s=>{s.built=true;return '整套材料已投入，确认机器背面电缆和输出方向'}],['试车检查',s=>!s.built?'请先完成搭建':!s.power?'从电缆侧接入匹配的 LV 电源':!s.ingot||s.circuit!==1?'漏斗装铜锭，设置 1 号电路':'',s=>'已具备拉丝条件，成品应进入木桶']]
})

const collect=s=>!s.idle?'让伙计恢复干活并脱离战斗':!s.visible||s.distance>12?'将可见、可达的掉落物放入 12 格内':s.claim?'指定了拾取者的物品受保护':s.trash&&(!s.street||s.age<10)?'杂物应在领地道路上遗留至少 10 秒':''
const deposit=s=>!s.access||s.box>20?'请提供 20 格内可用的未锁容器':s.trash!==(s.dest==='杂物桶')?'普通物资和道路杂物需要分箱':!s.free?'目标容器已满':''
const deliverable=s=>Math.min(8,s.stock,s.free)
function haul(s){const amount=deliverable(s);s.stock-=amount;s.free-=amount;return '已入库 '+amount+' 件，地面余 '+s.stock+' 件'}
add({
  id:'folk-pickup',title:'拾取、分类与入库',intro:'对比搬运工收集物资与居民清扫道路的条件，尝试把受保护物品或普通物资投入不合适的容器。',
  source:[band,civil],note:'选装 Astra 文明。按默认搬运上限每趟 8 件演练普通物资，清扫场景也用同一批次上限作试算。省略实际寻路和堆叠合并。',
  fields:{idle:['空闲且处于干活状态',true],visible:['可见且可达',true],distance:n('物品距离',10,30,'格'),claim:['指定了拾取者',false],trash:['属于杂物',false],street:['位于领地道路',true],age:n('遗留时间',10,120,'秒'),box:n('仓储距离',18,40,'格'),dest:pick('容器','普通箱','杂物桶'),access:['容器可用',true],stock:n('地面数量',12,64,'件'),free:n('可接收数量',32,64,'件')},
  presets:[['受保护的掉落物',{claim:true}],['道路杂物未满 10 秒',{trash:true,age:9,dest:'杂物桶'}],['投错箱子',{dest:'杂物桶'},1],['仓库已满',{free:0},1]],
  stats:s=>[['目标',s.trash?'道路杂物':'普通物资'],['本趟可送',collect(s)||deposit(s)?'0 件':deliverable(s)+' 件'],['剩余容量',s.free+' 件']],
  steps:[['判断拾取',collect,s=>'可收集地面物品'],['查找容器',deposit,s=>'已选中'+s.dest],['运送一趟',s=>collect(s)||deposit(s)||(!s.stock?'地面已清空':''),haul]],
  actions:[['继续搬运',s=>collect(s)||deposit(s)||(!s.stock?'地面已清空':''),haul]]
})

const scan=s=>!s.grief?'生物破坏规则已关闭，取物和挖掘停用':!s.loaded?'容器不在已加载区块':Math.max(s.x,s.y,s.z)>64?'任一轴超出 64 格感知范围':s.age<12?'新放容器有 12 秒保护期':s.locked?'账箱、锁箱和受保护容器会被跳过':!s.valuables?'箱里没有可取的贵重物品':''
const blocked=s=>scan(s)||(s.guard?'有可见铁傀儡或清醒伙计，盗贼回避':s.player<5?'生存玩家不足 5 格，盗贼撤退':s.wall||s.blocks>18?'路径受保护或单次需要清理超过 18 格障碍':'')
add({
  id:'folk-thief',title:'盗贼与仓库防护',intro:'分别测试隔墙感知、守夜威慑和近距离取物，比较新箱子、账箱和普通宝箱。',
  source:[thief,'forge/astra-thief/src/main/java/cn/minerealms/astrathief/ThiefConfig.java'],note:'选装 Astra 盗贼。场上已有盗贼，以三个轴的绝对距离和预设可达路线代替寻路，按不同种类占用赃物格。',
  fields:{x:n('横向距离 X',64,100,'格'),y:n('高度差 Y',2,100,'格'),z:n('纵向距离 Z',4,100,'格'),age:n('放置时间',12,120,'秒'),loaded:['容器区块已加载',true],grief:['允许生物破坏',true],locked:['容器受保护',false],guard:['看得见守卫',false],player:n('生存玩家距离',8,64,'格'),blocks:n('需挖障碍',4,30,'格'),wall:['保护阻挡取物',false],valuables:n('贵重物品种类',6,27,'种'),loot:n('赃物已占',0,5,'格')},
  presets:[['第 65 格',{x:65}],['箱子刚放好',{age:11}],['守卫醒着',{guard:true},1],['障碍过多',{blocks:19},1]],
  stats:s=>[['最远轴',Math.max(s.x,s.y,s.z)+' 格'],['感知',scan(s)?'跳过':'发现'],['剩余赃物格',5-s.loot]],
  steps:[['锁定目标',scan,s=>'感知到 '+s.valuables+' 种贵重物品'],['靠近容器',blocked,s=>{s.x=2;s.y=0;s.z=0;s.blocks=0;return '按预设路径到达取物位置'}],['取物并撤离',s=>blocked(s)||(Math.max(s.x,s.y,s.z)>2||s.blocks?'进入各轴不超过 2 格且无遮挡的位置':s.loot>=5?'赃物已满，直接撤离':''),s=>{const count=Math.min(5-s.loot,s.valuables);s.loot+=count;s.valuables-=count;return '取走 '+count+' 种贵重物品，余 '+s.valuables+' 种'}]]
})

const raidCheck=s=>!s.spawn?'非和平难度且需开启生物生成':s.zone==='交易所'?'火星星际交易所免疫袭击':s.zone!=='文明领地'&&s.bed>32?'请进入文明领地或靠近有效重生床 32 格内':''
function wave(i){
  const size=3+i*2
  return ['第 '+i+' 波',s=>!s.started?'先触发袭击':!s.spawn?'请检查难度和生物生成':s.dist>80?'返回袭击中心 80 格内':!s.clear?'清空生成位置':s.crowd+size>24?'整波还差 '+(s.crowd+size-24)+' 个名额，请清理附近敌人':'',s=>{s.crowd+=size;s.elapsed=Math.min(60,s.elapsed+(i>1?30:0));return '普通 '+(i+3)+' 人，精英 '+i+' 人，本波初始总生命 '+(30*(i+3)+45*i)}]
}
add({
  id:'raider-wave',title:'星际灾厄与三波袭击',intro:'在领地或重生床附近触发灾厄，检查三波援军的人数、间隔和出场上限。',
  source:[raid,forge+'frontier/raid/Incursions.java'],note:'按整个波次预检可用名额。实机可先派出部分敌人，再补齐余下成员。假设出场后均留在中心 64 格内，累计时间只计波间间隔。',
  fields:{zone:pick('触发地点','文明领地','野外','交易所'),bed:n('有效重生床距离',48,200,'格'),omen:['星际灾厄生效',true],spawn:['允许生成且非和平',true],started:['袭击已触发',false],dist:n('最近玩家距离',20,128,'格'),crowd:n('64 格内敌人数',0,24,'人'),clear:['有生成空地',true],elapsed:n('已过波间时间',0,60,'秒')},
  presets:[['交易所保护',{zone:'交易所'}],['离床太远',{zone:'野外',bed:33}],['第三波满员',{crowd:19,started:true,elapsed:30},3],['玩家离开',{dist:81,started:true},1]],
  stats:s=>[['可用名额',24-s.crowd+' 人'],['波次规模','5 / 7 / 9'],['间隔累计',s.elapsed+' 秒']],
  steps:[['触发袭击',s=>raidCheck(s)||(s.started?'已有袭击，继续原波次':!s.omen?'需要星际灾厄效果':''),s=>{s.omen=false;s.started=true;return '已登记袭击中心'}],wave(1),wave(2),wave(3)],
  actions:[['清空附近敌人',ok,s=>{s.crowd=0;return '腾出 24 个生成名额'}]]
})

const odds=s=>s.score<30?0:s.score>=100?100:10+8*Math.floor((s.score-30)/10)
const wanted=s=>s.wanted?'星际通缉期间暂停追杀':s.peace?'和平难度暂停追杀':s.score<30?'罪恶值未到 30 点':''
add({
  id:'raider-sin',title:'通缉与罪恶值追杀',intro:'改变罪恶值与随机抽值，测试刺客或大审判者的出现条件，以及载具、通缉和死亡对追杀的影响。',
  source:[raid,forge+'frontier/raid/Sin.java'],note:'从一次自然检查开始，手填 0 至 99 的抽值。普通城邦通缉与星际通缉分开。只试算现身时的基础生命和护甲。',
  fields:{score:['罪恶值',60,0,100,10,'点'],roll:n('抽值',15,99),wanted:['处于星际通缉',false],peace:['和平难度',false],seat:['坐在战斗载具上',false],safe:['有安全落脚点',true],max:n('玩家生命上限',20,100,'点',1),armor:n('玩家护甲',12,80,'点'),phase:pick('追杀状态','未触发','等待现身','追杀中')},
  presets:[['星际通缉中',{wanted:true}],['未抽中',{roll:34}],['载具暂缓',{seat:true,phase:'等待现身'},1],['审判者无落点',{score:100,safe:false,phase:'等待现身'},1]],
  stats:s=>[['追杀概率',odds(s)+'%'],['追杀者',s.score===100?'大审判者':s.score>=30?'刺客':'无'],['生命',s.score<30?'—':s.score===100?20+1.5*s.max:20+4*Math.floor((s.score-30)/10)],['护甲',s.score<30?'—':s.score===100?2.5*s.armor:s.armor]],
  steps:[
    ['自然判定',s=>wanted(s)||(s.phase!=='未触发'?'已有追杀，不能重复触发':s.roll>=odds(s)?'本次未抽中，可改抽值重试':''),s=>{s.phase='等待现身';return '记录追杀，等待现身条件'}],
    ['检查落点',s=>wanted(s)||(s.phase!=='等待现身'?'请先通过追杀判定':s.seat?'已保留本次追杀，离座后再试':!s.safe?'附近没有可用落点':''),s=>{s.phase='追杀中';return '按当前属性生成追杀者，施加失明和挖掘疲劳'}],
    ['模拟击败追杀者',s=>wanted(s)||(s.phase!=='追杀中'?'请先等待追杀者现身':''),s=>{s.phase='未触发';if(s.score===100){s.score=0;return '大审判者被击败，罪恶值清零'}return '追杀结束，罪恶值保留'}]
  ],
  actions:[['模拟玩家死亡',ok,s=>{s.phase='未触发';return '追杀结束，保留分值，重新计算在线 10 分钟间隔'}]]
})

const bomber=s=>s.model==='轰炸机'
const fire=s=>!s.pilot?'驾驶员需在驾驶位':s.cool?'请先等冷却结束':bomber(s)?!s.clear?'请清空弹舱下方':!s.creative&&!s.ammo?'生存模式需一件 TNT':'':s.angle>30?'将机炮仰角压到 30° 以内':''
function shoot(s){
  if(bomber(s)&&!s.creative)s.ammo--
  s.cool=bomber(s)?60:4
  if(s.zone==='城邦')s.alert='城邦通缉'
  if(s.zone==='交易所'&&bomber(s))s.alert='星际通缉'
  if(bomber(s))return '已垂直投放，冷却 60 刻。'+(s.zone==='交易所'?'驾驶员与场内非旁观玩家被通缉 40 分钟':'实际伤害取决于落点')
  return s.target<=64&&s.clear?'命中可见目标，基础伤害 28 点':'机炮已开火，目标超距或遭遮挡'
}
add({
  id:'combat-air',title:'战斗机与轰炸机',intro:'比较两款单座飞机的升限、开火条件与射击冷却，观察城邦和交易所上空的通缉变化。',
  source:[plane,vehicles+'Aircraft.java',vehicles+'AirWeapons.java'],
  note:'按单次操作判定，区域按射手位置或投弹口正下方选择。机底升至 1,000 格仍可平飞。忽略飞行惯性、爆炸和地形破坏。',
  fields:{model:pick('机型','战斗机','轰炸机'),pilot:['驾驶员就位',true],height:n('机底高度 Y',120,1000,'格'),rise:n('请求爬升',80,1000,'格'),zone:pick('所在区域','野外','城邦','交易所'),angle:n('机炮仰角',20,90,'°',-90),target:n('机炮目标距离',45,128,'格'),clear:['射线或弹舱通畅',true],ammo:n('背包 TNT',3,64,'件'),creative:['创造模式',false],cool:n('剩余冷却',0,60,'刻'),alert:pick('警报','无','城邦通缉','星际通缉')},
  presets:[['仰角 31°',{angle:31},1],['轰炸机空仓',{model:'轰炸机',ammo:0},1],['弹舱受阻',{model:'轰炸机',clear:false},1],['武器冷却',{cool:3},1]],
  stats:s=>[['机体满血',bomber(s)?'320':'200'],['爬升余量',1000-s.height+' 格'],['射击间隔',bomber(s)?'60 刻':'4 刻'],['警报',s.alert]],
  steps:[['垂直爬升',s=>!s.pilot?'请登机':'' ,s=>{s.height=Math.min(1000,s.height+s.rise);return s.height===1000?'已到升限，可平飞或下降':'机底已到 Y = '+s.height}],['检查武器',fire,s=>bomber(s)?'弹舱下方净空，可以投放':'射程 64 格，单发基础伤害 28'],['开火',fire,shoot]],
  actions:[['等待冷却',ok,s=>{const t=s.cool;s.cool=0;return '已等待 '+t+' 刻'}],['再开一发',fire,shoot]]
})

const aa=s=>s.type==='防空机枪',tank=s=>s.type==='装甲车'||s.type==='弹簧坦克'
const deploy=s=>!tank(s)&&!s.ground?'在坚实地面部署枪架':tank(s)&&s.height<2.5?'车顶炮塔升起需要 2.5 格净高':''
const angle=s=>aa(s)?s.angle<30?'防空机枪仰角至少 30°':'':s.angle>35?'陆地武器仰角最多 35°':tank(s)&&s.angle< -12?'车载炮塔只能向下压 12°':''
const armed=s=>deploy(s)||angle(s)||(s.cool?'冷却中，请先等待':!s.creative&&(!s.ammo||s.round!==(aa(s)?'防空弹':'陆地弹'))?'检查弹种和背包余量':'')
function volley(s){
  s.cool=tank(s)?8:4;if(!s.creative)s.ammo--
  if(s.inTown)s.alarm=true
  return !s.clear||s.distance>(aa(s)?1100:110)?'已射击，超出射程或被遮挡':aa(s)?'命中，基础伤害 38 至 45 点':'命中，基础伤害 18 点'
}
add({
  id:'combat-mount',title:'地面枪架与装甲车',intro:'在防空、陆地机枪和车载炮塔间切换，复现仰角交叠、弹种不符、超距和城邦警报。',
  source:[plane,vehicles+'MountedGun.java',vehicles+'AirWeapons.java'],note:'按固定目标和一次射击演练，净空含已加载射线。生存模式下射空也扣弹。城邦内驾驶装甲车本身即可触发警报。',
  fields:{type:pick('平台','防空机枪','陆地机枪','装甲车','弹簧坦克'),ground:['地面有支撑',true],height:['车顶净高',3,0,6,0.5,'格'],angle:n('仰角',32,90,'°',-90),clear:['视线已加载且净空',true],distance:n('直线距离',100,1600,'格'),round:pick('装入弹种','防空弹','陆地弹'),ammo:n('背包余弹',20,128,'发'),creative:['创造模式',false],inTown:['位于城邦',false],alarm:['城邦已报警',false],cool:n('剩余冷却',0,8,'刻')},
  presets:[['低于防空射角',{angle:29},1],['误装陆地弹',{round:'陆地弹'},2],['车库净高不足',{type:'装甲车',height:2,round:'陆地弹'}],['底座悬空',{ground:false}]],
  stats:s=>[['有效仰角',aa(s)?'30° 至 90°':tank(s)?'−12° 至 35°':'−90° 至 35°'],['射程',aa(s)?'1,100 格':'110 格'],['射速',tank(s)?'2.5 发 / 秒':'5 发 / 秒'],['警报',s.alarm?'已触发':'无']],
  steps:[['部署并就座',deploy,s=>{if(tank(s)&&s.inTown)s.alarm=true;return s.type+' 已就位'}],['对准目标',angle,s=>'当前仰角 '+s.angle+'° 在操作范围内'],['试射一发',armed,volley]],
  actions:[['冷却归零',ok,s=>{s.cool=0;return '可以再次检查射击条件'}],['再开一发',armed,volley]]
})

const arclight=s=>s.gun==='弧光 AMR'
const taczCheck=s=>!s.enabled?'需同时安装 TaCZ 并开启联动':arclight(s)&&s.round!=='贫铀合金弹'?'弧光只接受贫铀合金弹':!arclight(s)&&s.round!==s.current&&(s.mag||s.chamber||s.busy)?'换弹种前清空枪膛及弹匣，等待动作结束':!s.loose?'副手需有散装样弹':''
const push=s=>!s.enabled||!arclight(s)?'按枪包结算':!s.recoil||!s.float?'约 0.05 格/刻':s.retro&&s.mark?'约 0.20 格/刻':'约 0.25 格/刻'
add({
  id:'combat-tacz',title:'TaCZ 弹种与失重反推',intro:'试切 M95、M107 弹种，或用弧光 AMR 比较地面、漂浮及太空适配后的单次反推。',
  source:['docs/wiki/tacz.md',forge+'compat/tacz/TaczRetrofit.java'],
  note:'选装 TaCZ。只演练一次选弹、单发装填与射击，副手样弹在选弹时保留。按文档估算弧光反推，省略碰撞与输入。太空适配开关默认关闭。',
  fields:{enabled:['联动已启用',true],gun:pick('游戏武器','弧光 AMR','M95','M107'),current:pick('当前弹种','贫铀合金弹','.50 BMG'),round:pick('副手样弹','贫铀合金弹','.50 BMG'),loose:n('散装样弹',8,30,'发'),mag:n('弹匣余量',0,5,'发'),chamber:['膛内有弹',false],busy:['操作未结束',false],float:['自由漂浮',true],recoil:['启用失重反推',true],retro:['开启太空适配配置',false],mark:['已有改装标记',false]},
  presets:[['枪膛未清空',{gun:'M95',current:'.50 BMG',chamber:true}],['弧光错弹',{round:'.50 BMG'}],['联动停用',{enabled:false}]],
  stats:s=>[['反推',push(s)],['当前弹种',s.current],['膛内',s.chamber?'有弹':'空'],['减推',s.float&&s.enabled&&s.recoil&&s.mark&&s.retro?'20%':'未生效']],
  steps:[
    ['确认样弹',taczCheck,s=>{s.current=s.round;return arclight(s)?'弧光使用专用弹种':'按 Shift + F 选择弹种，本次未扣样弹'}],
    ['单发装填',s=>taczCheck(s)||(s.busy?'等待当前动作完成':s.chamber?'膛内已有弹，转到试射阶段':''),
      s=>{s.loose--;s.chamber=true;return '从散装样弹中装入一发'}],
    ['低重力试射',s=>!s.enabled||!s.chamber||s.busy?'核对联动、枪膛状态和当前动作':arclight(s)&&s.current!== '贫铀合金弹'?'弧光只使用专用弹种':'',s=>{s.chamber=false;return '单次反推'+push(s)}]
  ],
  actions:[['退弹并等待',s=>s.mag+Number(s.chamber)+s.loose>30?'请先为退弹腾出位置':'',s=>{const count=s.mag+Number(s.chamber);if(s.current===s.round)s.loose+=count;s.mag=0;s.chamber=false;s.busy=false;return '退回 '+count+' 发'+s.current+'，不同弹种另存'}]]
})

const saber={'霞光':['EV',10,1024,15],'恒星':['IV',10,512,10],'蚀影':['IV',20,4096,32],'日冕':['LuV',20,2048,16]}
const tiers=['HV','EV','IV','LuV','ZPM','UV']
const spec=s=>saber[s.model]
const battery=s=>!s.discharge?'请用副手可放电的 GT 物品电池':tiers.indexOf(s.tier)<tiers.indexOf(spec(s)[0])?'电池等级至少为 '+spec(s)[0]:s.eu<spec(s)[2]?'电池还差 '+(spec(s)[2]-s.eu)+' EU':''
const strikeCheck=s=>battery(s)||(s.cool?'等待恢复完成':!s.dummy&&(!s.valid||s.immune)?'选可见、非同盟且不免疫光剑的敌怪':'')
function strike(s){s.eu-=spec(s)[2];s.cool=spec(s)[3];return '基准伤害 '+spec(s)[1]+'，本次扣除 '+spec(s)[2]+' EU'}
add({
  id:'armory-gear',title:'格雷武库与演练假人',intro:'用四把光剑对比基础伤害、恢复时间和可用次数，再切换到有免疫标签的敌怪。',
  source:[gear,arm+'Gear.java'],note:'选装格雷武库与 GTCEu。按一次有效攻击取无甲基准，演练照常耗电。免疫目标在本页预检时拦截，省略实战护甲及状态。',
  fields:{model:pick('光剑',...Object.keys(saber)),tier:pick('副手电池等级','IV','HV','EV','LuV','ZPM','UV'),discharge:['GT 物品电池可放电',true],eu:n('剩余电量',8192,2000000,'EU'),dummy:['使用演练假人',true],valid:['可见且敌对',true],immune:['目标免疫光剑',false],cool:n('剩余冷却',0,32,'刻')},
  presets:[['电池方块',{discharge:false}],['电压不足',{model:'日冕'}],['免疫敌怪',{dummy:false,immune:true},1],['缺电',{eu:1023}]],
  stats:s=>[['基础伤害',spec(s)[1]+' 点'],['每次消耗',spec(s)[2]+' EU'],['剩余次数',battery(s)?'0':String(Math.floor(s.eu/spec(s)[2]))],['恢复',spec(s)[3]+' 刻']],
  steps:[['检查副手',battery,s=>'电池达到 '+spec(s)[0]+' 要求'],['检查目标',strikeCheck,s=>s.dummy?'演练假人按无甲基础值读数':'通过敌对和免疫检查'],['结算一次',strikeCheck,strike]],
  actions:[['等待恢复',ok,s=>{s.cool=0;return '恢复完成'}],['再次演练',strikeCheck,strike]]
})

const room=s=>!s.chapter?'先在主世界磁石读完 IV 落星计划第一章':!s.ready?'核对主世界、非和平难度和档案桌上方 3 × 5 × 3 净空':s.size>8?'每场最多八人':!s.time?'场次超时，请重新开场':''
const answer=s=>s.distance<=12&&(s.distance>=5)===s.outer||s.size>1&&s.partner
function bell(s){
  const success=answer(s)
  s.time=Math.max(0,s.time-(success?5:10))
  s.outer=!s.outer
  return (success?'应答正确，经过 5 秒':'全员站错，经过 5 秒并额外扣 5 秒')+'，下次请站在圈'+(s.outer?'外':'内')
}
function damage(s){
  const floor=s.hp>60?60:s.hp>30?30:0
  const hits=Math.ceil((s.hp-floor)/Math.min(10,s.hit))
  s.hp=floor;if(floor===30)s.shell=3
  return '累计 '+hits+' 次有效命中，剩余 '+s.hp+' 点生命'+(floor===30?'，石冠出现':'')
}
const inFight=s=>room(s)||(s.distance>12?'请回到巨像 12 格内':s.shell?'先剥掉石冠':'')
add({
  id:'armory-night',title:'落星计划 · 河港夜班',intro:'站圈回应钟声，观察巨像在 60 和 30 点生命时的阶段保护，再选择普通命中或碎冠解除石冠。',
  source:[gear,arm+'Colossus.java'],note:'选装格雷武库。每次响钟推进 5 秒，攻击按有效命中合算，省略走位时间及命中间隔。圈内小于 5 格，圈外从 5 格算起，超过 12 格无效。',
  fields:{chapter:['已读磁石第一章',true],ready:['档案桌场地合格',true],size:n('参与人数',1,10,'人',1),distance:n('本人距巨像',4,20,'格'),partner:['另有队友站对',false],outer:['本轮要求圈外',false],time:n('场次剩余',120,120,'秒'),hit:n('单次命中伤害',10,50,'点',1),hp:n('巨像生命',90,90,'点'),shell:n('石冠层数',0,3,'层'),mode:pick('破冠方式','普通命中','落星一号'),used:['本场已用碎冠',false],receipt:['已收录回执',false]},
  presets:[['章节未读',{chapter:false}],['错位超时',{time:10,distance:5},1],['碎冠已用',{hp:30,shell:3,mode:'落星一号',used:true},4],['超过应答区',{distance:13},2]],
  stats:s=>[['站位要求',s.outer?'圈外':'圈内'],['应答',answer(s)?'正确':'错位'],['每击上限',Math.min(10,s.hit)+' 点'],['剩余',s.time+' 秒']],
  steps:[
    ['加入档案桌',room,s=>'已登记 '+s.size+' 人，第一次响钟应站在圈内'],
    ['推进一次钟声',room,bell],
    ['第一次熄灯',s=>inFight(s)||(s.hp<=60?'第一段已结束，跳至下一阶段':''),damage],
    ['第二次熄灯',s=>inFight(s)||(s.hp<=30||s.hp>60?'本阶段生命应为 31 至 60 点':''),damage],
    ['解除石冠',s=>room(s)||(s.distance>12?'请回到场内':!s.shell?'当前没有石冠':s.mode==='落星一号'&&s.used?'共享机会已用，请改普通命中':''),
      s=>{const count=s.shell;s.shell=0;if(s.mode==='落星一号'){s.used=true;return '已使用本场共享碎冠机会，藏品保留'}return count+' 次命中解除石冠'}],
    ['收录回执',s=>inFight(s)||(s.hp>30||!s.hp?'须在最后一段完成有效命中':''),s=>{const msg=damage(s);const old=s.receipt;s.receipt=true;return msg+(old?'，回执已收录，不重复发奖':'，收录第七号回执')}]
  ],
  actions:[['再等一次钟响',room,bell],['切换内外站位',ok,s=>{s.distance=s.distance<5?6:4;return '移动到 '+s.distance+' 格处'}]]
})
})();
