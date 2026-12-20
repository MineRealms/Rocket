(()=>{
const q=(k,n=1,m=1000000,u='')=>[k,n,0,m,1,u],b=(k,x=true)=>[k,x],c=(k,...a)=>[k,a[0],a],ok=()=>'',doc='docs/',fj='forge/src/main/java/cn/minerealms/ImmersiveAstra/',hv=fj+'hv/',ground=hv+'gt/HvGroundMachine.java',wiki=doc+'wiki/README.md'
let group='发射与飞行'
function make(id,title,intro,source,fields,presets,stats,steps,note,actions=[],extra={}){lab({id,title,intro,source,fields,presets,stats,steps,note,actions,group,...extra})}
group='主带与打捞'
const belt=doc+'asteroid-belt.md',haz=doc+'64-belt-hazards.md',salv=doc+'orbital-salvage.md',drive=['IV 裂变 I','LuV 裂变 II','ZPM 聚变 I','UV 聚变 II','UHV 曲率'],i=s=>drive.indexOf(s.engine)
make('survey','主带雷达与遗址','切换扫描距离，依次解锁五种遗址的设备与记录匣。',[belt],
{radar:c('扫描','常规','远程','深空'),d:q('遗址距离',850,10000,'格'),site:c('遗址','废弃中继站','空心矿井','拾荒者停船点','双叶封存库','异常观测所'),a:b('第一处设备可用'),z:b('第二处设备可用'),rear:b('后舱探头可用'),sneak:b('潜行取样',false),taken:b('记录已领取',false)},
[['超出回波',{d:3000}],['后舱失联',{site:'异常观测所',rear:false}],['旧记录匣',{taken:true}]],
s=>[['探测半径',rad(s)+' 格'],['首要目标',task(s)[0]],['下一目标',task(s)[1]]],
[['扫描',s=>s.d>rad(s)?'目标超出当前半径，请扩大扫描范围':'',s=>'已找到'+s.site],
['启动首台',s=>s.a?'':'检查'+task(s)[0],s=>task(s)[0]+'完成'],
['联动设备',s=>!s.z?'检查'+task(s)[1]:s.site==='异常观测所'&&!s.rear?'校准第三只后舱探头':'',s=>'记录匣已解锁'],
['领取记录',s=>s.taken?'记录已经取走':'',s=>{s.taken=true;return s.site==='异常观测所'?(s.sneak?'共振晶脉，裂隙封闭':'相位矿芯'):'已完成遗址记录检查'}]],
'模拟设备顺序和扫描半径。历史回波、地形、战斗与随机奖励由游戏决定。')
function rad(s){return {常规:1024,远程:2048,深空:6144}[s.radar]}
function task(s){return {废弃中继站:['西翼电网','东翼供氧'],空心矿井:['锁定矿匣','启动绞盘'],拾荒者停船点:['破译识别码','解开吊索'],双叶封存库:['西库供电','东库供电'],异常观测所:['西侧探头','东侧探头']}[s.site]}
make('tow','货舱切离与拖曳','选择推进等级和舱体大小，检查切离、牵引、返航和复位。',[belt],
{engine:c('动力',...drive),n:q('舱体方块',64,500,'格'),cut:q('距货桶',5,32,'格'),open:b('桶盖关闭且已解线'),aboard:b('舱内有人',false),d:q('拖挂距离',20,100,'格'),clear:b('航道净空且区块就绪'),port:b('母港有泊位及复位空间'),angle:['朝向',0,0,270,90,'°']},
[['重舱超限',{n:65}],['有人未下船',{aboard:true}],['泊位被占',{port:false}]],s=>[['单程',[150,105,75,50,16][i(s)]+' 秒'],['拖曳上限',s.n>64?'5.4 格/s':'9.6 格/s'],['方位',s.angle+'°']],
[['切离',s=>!s.n?'选择实体舱段':s.cut>6?'靠近至 6 格内':s.aboard?'清空舱内成员':!s.open?'关桶并移除外接设备':'',s=>'已切离 '+s.n+' 格'],
['加速牵引',s=>!s.clear?'移开遮挡并加载航道':s.d>=28?'达到 28 格会停加速，缩短拖距':'',s=>'可以继续加速'],
['返航',s=>s.aboard||s.d>32?'空舱且距驾驶员不超过 32 格':s.n>64&&!i(s)?'重舱需要 LuV 裂变 II 或更高动力':!s.port?'等母港泊位空闲':'',s=>'抵达母港'],
['复位',s=>s.port&&s.clear?'':'清空复位位置',s=>'以 '+s.angle+'° 复位，货桶可接发货总线']],
'假设拥有权限并已备好返航工质，按输入的净空状态检查。',[['转向 90°',ok,s=>{s.angle=(s.angle+90)%360;return '预览朝向 '+s.angle+'°'}]])
make('mining-head','船载采矿头','制动后用货运模块上的木桶采矿，核算返航余电和工具寿命。',[doc+'vessel-docking.md'],
{driver:b('船主在船且制动'),red:b('桶盖朝外且红石开启'),rock:b('无据点小岩体且无遮挡'),d:q('距岩面',12,64,'格'),tool:q('镐耐久',8),free:q('可再接收',4,10000,'次'),energy:q('扣除导航预留后的电量',540960,200000000,'EU'),done:q('采下',0,100000,'格')},
[['刚好差 1 EU',{energy:508191}],['够不到岩面',{d:13}]],s=>[['还能采',remaining(s)+' 格'],['额外保留','500,000 EU'],['已采',s.done+' 格']],
[['制动',s=>s.driver?'':'船主入舱并制动',s=>'停止飞行'],['对准',s=>!s.red?'检查红石和桶盖':!s.rock||s.d>12?'对准 12 格内无遮挡的小岩体':'',s=>'采矿头已就位'],['采下一格',canMine,mine]],
'每次作业取一格。用可接收次数表示剩余容量，忽略随机掉落和实际寻路。',[['再采一格',canMine,mine]])
function remaining(s){return Math.max(0,Math.min(s.tool,s.free,Math.floor((s.energy-500000)/8192)))}
function canMine(s){return !s.driver||!s.rock||!s.red||s.d>12?'先制动、通电并对准 12 格内小岩体':!s.tool?'更换镐':!s.free?'腾空货桶':!remaining(s)?'导航预留以外还需 508,192 EU':''}
function mine(s){s.tool--;s.energy-=8192;s.free--;s.done++;return '采下一格，扣除 8,192 EU 和 1 耐久'}
const loss=s=>s.offset>96||s.cover?0:s.shield&&s.eu>=24000?9:18
make('debris','碎屑流与船损','模拟一次预警后的撞击，比较掩体、横移、护幕与外板。',[haz],
{active:b('配对且有人值守的自由飞船'),tutorial:b('教学区保护中',false),offset:q('离预警中心',60,300,'格'),cover:b('岩体遮挡',false),shield:b('护幕已开'),eu:q('船电',48000,10000000,'EU'),armor:q('迎击面外板',6,100),hp:q('结构',100,100),patch:q('修补片',4),port:b('已停港',false)},
[['无人值守',{active:false}],['结构归零',{armor:0,hp:8,shield:false}]],s=>[['单次预计损失',loss(s)+' 点'],['结构',s.hp+' / 100'],['护幕',s.shield&&s.eu>=24000?'可用':'未生效']],
[['触发预警',s=>!s.active||s.port?'离港进入自由飞行并安排值守':s.tutorial?'离开教学保护或等待保护结束':'',s=>'预警 45 秒，移出 96 格或寻找遮挡'],
['撞击结算',ok,s=>{let n=loss(s);if(n===9)s.eu-=24000;s.hp=Math.max(0,s.hp-Math.max(0,n-s.armor));s.armor=Math.max(0,s.armor-n);return n?'损失 '+n+' 点':'本轮躲避成功'}],
['检查结构',s=>s.hp?'':'已失能，需撤离或由船主回收',s=>s.hp<100?'结构受损，最后 20 点需进港维修':'结构完好']],
'模拟常规碎石命中一次，忽略首次擦碰保护与实际碰撞轨迹。结构维修只算整段上限。',[['修复结构',s=>!s.hp?'已失能':s.patch<2?'需两片修补片':s.hp>=(s.port?100:80)?'已达当前维修上限':'',s=>{s.patch-=2;s.hp=Math.min(s.port?100:80,s.hp+20);return '结构恢复至 '+s.hp}]])
make('wreck','轨道废站救援','在母站旁接入漂流维修站，恢复两翼中继并检查奖励。',[salv],
{owner:b('站主且站体完好空闲'),dist:q('距核心',6,64,'格'),eva:b('舱外服可用'),cu:q('铜板'),torch:q('红石火把'),west:b('西翼已修复',false),east:b('东翼已修复',false),got:b('已领信标灯',false)},
[['西翼缺料',{cu:0}],['离核心太远',{dist:9}],['已领过奖励',{got:true}]],s=>[['中继器',(+s.west + +s.east)+' / 2'],['巡防机',s.west&&s.east?'待机':'警戒'],['信标灯',s.got?'已领取':'待领取']],
[['接驳',s=>!s.owner||s.dist>8?'站主在完好空闲的核心 8 格内操作':!s.eva?'废站失压，先准备有电有氧的宇航服':'',s=>'由南侧引桥进入废站'],
['修复西翼',s=>!s.west&&!s.cu?'补一块铜板':'',s=>{if(!s.west)s.cu--;s.west=true;return '西翼恢复供电'}],
['修复东翼',s=>!s.east&&!s.torch?'补一支红石火把':'',s=>{if(!s.east)s.torch--;s.east=true;return '东翼水母平静'}],
['交付',s=>s.got?'本座站已领取过奖励':!s.west||!s.east?'先修复两侧中继':'',s=>{s.got=true;return '获得 6 盏极光信标灯'}]],'示例按西、东顺序修复，游戏内可交换顺序。默认已持有寻迹仪并有足够接驳空间。')
})();
