'use strict'
const base='https://github.com/MineRealms/Rocket/blob/'+CATALOG.commit+'/',gal='assets/gallery/'
const groups=[
 ['发射与飞行','试车、发射、遥测与认证','从零件试制到个人载人资格，检查能否点火、何时跨维，以及返回舱有没有带回有效数据。','07-overview.png','trajectory','飞行计算器','hv_p01_kit'],
 ['轨道工程','空间站建造、运行与登月','把分批运抵的建材装成 S-0，扩建舱段，平衡气压、发电与散热，再从母站往返月球。','05-station-cylindrical-master-view.png','orbit-cabin','舱段施工','s0_station_core_item'],
 ['运输与自动化','货运、造船与自动工厂','从两块层压板上行到四块热控板回库，逐笔核对货物、签收和工作流信号，测试船坞与电梯。','07-telemetry-flat-exterior.png','workflow','热控板工作流','station_cargo_kit'],
 ['行星与勘探','远征、采样与地外定居','选择远征目的地和装备，试摆采样设备，追踪跨星原料。也可以直接进入遗址、交易和生态任务。','14-03-martian-surface.png','planet-expedition','航图远征','core_sampler'],
 ['主带与打捞','遗址、拖曳与船体防护','定位主带遗址，停船开采小岩体，带回活动货舱。试算碎石撞击和护幕能耗，修复废站中继。','hero.png','tow','货舱拖曳','belt_orbital_atlas'],
 ['魔法与折跃','轨道研究与异界往返','选装魔法联动后，用星辉观测和炼金研究开启裂隙，或用两条 IV 推进记录取得折跃许可。','02-rocketflow-gate-open.png','observation','光谱观测','starlight_badge_iv'],
 ['文明与战斗','城邦、雇佣与防卫','模拟村庄用工、袭击、飞行器和防卫作业。文明、盗贼、格雷武库与 TaCZ 相关项目需要对应附属。','05-venus-prism.png','combat-air','机型试飞','space_fighter_kit']
]
const byGroup=d=>groups.findIndex(g=>g[0]===d.group)
const phaseNames={PAD:'待发',COUNTDOWN:'倒计时',IGNITION:'点火',ASCENT1:'一级上升',SEPARATION:'级间分离',ASCENT2:'二级上升',COAST:'滑行',ORBIT:'入轨',DEORBIT:'离轨',REENTRY:'再入',PARACHUTE:'降落伞',LANDED:'已着陆'}
function graph(d,s){
 const f=d.trace(s), data=f.data, end=data.at(-1)[0], row=data.find(a=>a[0]>=s.time)||data.at(-1)
 const x=a=>12+a/end*576,y=a=>124-a/f.peak*107
 const pts=data.map(a=>x(a[0]).toFixed(2)+','+y(a[2]).toFixed(2)).join(' ')
 return '<div class="trace"><div class="row"><b>'+phaseNames[row[1]]+'</b><span class="mono">T + '+row[0].toFixed(2)+' s　/　'+end.toFixed(1)+' s</span></div>'+
 '<svg viewBox="0 0 600 142" role="img" aria-label="飞行高度随时间的轨迹"><defs><linearGradient id="curve" x2="0" y2="1"><stop stop-color="#72ebbf" stop-opacity=".28"/><stop offset="1" stop-color="#72ebbf" stop-opacity="0"/></linearGradient></defs><path d="M12 17H588 M12 70H588 M12 124H588" stroke="#314047"/><polygon fill="url(#curve)" points="12,124 '+pts+' 588,124"/><path d="M12 '+y(100000)+'H588" stroke="#daa065" stroke-dasharray="5 5"/><text x="15" y="'+(y(100000)-4)+'" font-size="10" fill="#ffc98a">100 km</text><polyline fill="none" points="'+pts+'" stroke="#84f6cf" stroke-width="2"/><path d="M'+x(row[0])+' 12V125" stroke="#f6fff9"/><circle r="5" cx="'+x(row[0])+'" cy="'+y(row[2])+'" fill="#92f3cd" stroke="#0a1616" stroke-width="2"/></svg>'+
 '<input aria-label="拖动回放时刻" type="range" min="0" max="'+end+'" step="0.01" value="'+Math.min(end,s.time)+'" id="scrub"><div class="row hint"><span>0 秒</span><span>垂直速度 '+row[4]+' m/s　·　分离 '+row[7]+' 次</span><span>'+end.toFixed(1)+' 秒</span></div><div class="tools phases">'+data.filter((a,i)=>!i||a[1]!==data[i-1][1]).map(a=>'<button class="'+(a[1]===row[1]?'selected':'')+'" data-time="'+a[0]+'">'+phaseNames[a[1]]+'</button>').join('')+'</div></div>'
}
function visual(d,h){
 const s=h.values
 if(d.trace)return graph(d,s)
 if(d.detail)return '<div class="detail">'+esc(d.detail(s))+'</div>'
 if(d.inspect){
  const r=d.inspect(s)
  if(r.error)return '<div class="detail warn">'+esc(r.error)+'</div>'
  return '<div class="detail wiring">'+r.issues.map(([id,x])=>'<div class="warn">'+esc(id)+' · '+esc(x)+'</div>').join('')+
  '<div class="tools">'+r.nodes.map(x=>'<span class="'+(r.reach.has(x.id)?'mint':'subtle')+'">'+esc(x.id)+'　'+esc(Object.hasOwn(CATALOG.nodes,x.type)?CATALOG.nodes[x.type][0]:x.type)+'</span>').join('')+'</div>'+
  r.links.map(x=>'<div class="mono">'+esc(x.from+'.'+x.out)+'　→　'+esc(x.to+'.'+x.in)+'</div>').join('')+'<small>绿色节点可从事件触达，灰色节点留在草稿。</small></div>'
 }
 if(d.id==='orbit-light'){
  const color='#'+[s.red,s.green,s.blue].map(x=>x.toString(16).padStart(2,'0')).join('').toUpperCase()
  return '<div class="detail"><div class="row"><label>预览灯色　<input type="color" aria-label="灯色" id="dimmer" value="'+color+'"></label><span class="mono">'+color+'　/　档位 '+s.level+'</span></div><div style="height:24px;margin:22px auto;width:'+25*(Number(s.length)||1)+'%;opacity:'+s.level/4+';background:'+color+';box-shadow:0 0 20px '+color+'88"></div></div>'
 }
 if(d.id==='orbit-cabin'){
   let cells='',r=s.radius,inside=(x,y)=>s.shape==='方形'?Math.max(x,y)<=r:4*(x*x+y*y)<=(2*r+1)**2
   for(let a=-r;a<=r;a++)for(let b=-r;b<=r;b++){
     let x=Math.abs(a),y=Math.abs(b),type=!inside(x,y)?0:inside(x+1,y+1)?1:2
     if(type)cells+='<rect x="'+(a+r)*10+'" y="'+(b+r)*10+'" width="9" height="9" fill="'+['','#21333d','#83e7c9'][type]+'"/>'
   }
   return '<div class="diagram"><svg viewBox="0 0 '+(r*2+1)*10+' '+(r*2+1)*10+'">'+cells+'</svg><div><b>'+s.shape+'截面 · '+s.kind+'</b><p>宽 '+(2*r+1)+' 格，舱深 '+s.depth+' 格<br>'+s.arms+' 台 '+s.tier+' 臂，最多 '+s.arms*2+' 格 / 刻</p><small>亮色为侧壁，深色为内部净空</small></div></div>'
 }
 if(d.id==='workflow')return '<div class="chain">'+[['地面',s.earth+' 层压板'],['上行 A',s.input+' 层压板'],['轨道',s.out+' 热控板'],['下行 B',s.result+' 热控板']].map(([t,v])=>'<div><small>'+t+'</small><b>'+v+'</b></div>').join('<i>→</i>')+'</div>'
 if(d.id==='orbit-moon')return '<div class="chain">'+['地球轨道','月球轨道','月面','已回母站'].map(t=>'<div class="'+(s.phase===t?'mint':'')+'">'+t+'</div>').join('<i>→</i>')+'</div>'
 if(d.id==='telemetry-board')return '<div class="detail">拼板预览<div style="width:min(100%,310px);aspect-ratio:'+Math.max(1,s.w)+'/'+Math.max(1,s.h)+';max-height:150px;background:linear-gradient(#335154 1px,transparent 1px),linear-gradient(90deg,#335154 1px,transparent 1px);background-size:'+100/Math.max(1,s.w)+'% '+100/Math.max(1,s.h)+'%;border:1px solid #79e0c7;margin:12px auto"></div></div>'
 const meters={
 'orbit-starter':[['已交付建材',s.sent,s.quote]],'orbit-grid':[['当前工业热量',s.heat,2400]],'orbit-airlock':[['氧气',s.oxygen,18000],['吸收剂',s.scrub,18000]],
 eva:[['服内电量',s.power,1600000],['剩余耗材',s.air,1800]],route:[['库存与目标',s.stock,s.target]],relay:[['中继维护周期',s.age,72000]],handoff:[['物理高度',s.h,100000],['目标区块',s.loaded,9]],stand:[['试车进度',s.ticks,400]],observation:[['曝光',s.x,20]],debris:[['迎击面',s.armor,100],['结构',s.hp,100]]
 }[d.id]
 if(meters)return '<div class="meters">'+meters.map(([name,a,m])=>'<div class="row hint"><span>'+name+'</span><span class="mono">'+a+' / '+m+'</span></div><progress value="'+Math.min(m,a)+'" max="'+m+'"></progress>').join('')+'</div>'
 return ''
}
