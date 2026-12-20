(()=>{
const pins=CATALOG.nodes,root='common/src/main/java/cn/minerealms/ImmersiveAstra/workflow/'
function template(mode){
 const a={schema:1,name:'材料上行',nodes:[{id:'start',type:'manual',x:0,y:0,params:{}},{id:'order',type:'freight_request',x:260,y:0,params:{asset:'demo_route',value:2}},{id:'wait',type:'freight_wait',x:520,y:0,params:{timeout:24000}}],links:[{from:'start',out:'next',to:'order',in:'in'},{from:'order',out:'next',to:'wait',in:'in'},{from:'order',out:'request',to:'wait',in:'request'}]}
 if(mode===1)a.links.pop()
 if(mode===2)a.links[2].out='next'
 if(mode===3)a.nodes[1].params={}
 if(mode===4)a.nodes[2].id='order'
 return JSON.stringify(a,null,2)
}
const named=s=>typeof s==='string'&&/^[a-zA-Z0-9_.:-]{1,96}$/.test(s)
const obj=x=>x!==null&&typeof x==='object'&&!Array.isArray(x)
const checkDepth=(o,n=1)=>!o||typeof o!=='object'||(n<=16&&Object.values(o).every(x=>checkDepth(x,n+1)))
const req={branch:['condition'],wait_until:['condition'],not:['condition'],join:['first','second'],and:['a','b'],or:['a','b'],compare:['a'],equal_text:['a'],math:['a'],freight_wait:['request'],cargo_handoff:['destination','item'],pipe_switch:['destination'],route_carrier:['pad'],elevator_dispatch:['route'],when_stock:['item']}
function inspect(s){
 let g
 const res={bytes:new TextEncoder().encode(s.json).length,issues:[],nodes:[],links:[],reach:new Set()}
 const stop=x=>({...res,error:x})
 if(res.bytes>36000)return stop('模板超出 36,000 字节')
 try{g=JSON.parse(s.json)}catch{return stop('无法解析 JSON，请检查引号、逗号和括号')}
 if(!obj(g)||!checkDepth(g)||String(g.schema)!=='1'||typeof g.name!=='string'||g.name.length>80||/[\x00-\x1f\x7f-\x9f]/.test(g.name)||!Array.isArray(g.nodes)||!Array.isArray(g.links))return stop('需要版本 1 的模板和有效的 name、nodes、links，嵌套最多 16 层')
 const {nodes,links}=g
 if(nodes.length>256||links.length>768)return stop('模板最多容纳 256 个节点与 768 条连线')
 const map=new Map(),seen=new Set(),incoming=new Map(),exec=new Map(),issue=(id,e)=>res.issues.push([id,e])
 for(const x of nodes){
   if(!obj(x)||!named(x.id)||!named(x.type)||!obj(x.params)||Object.keys(x.params).length>32||![x.x,x.y].every(n=>typeof n==='number'&&Math.abs(n)<=100000))return stop('节点编号、类型、坐标或参数不合规')
   if(map.has(x.id))return stop('重复的节点编号 '+x.id)
   map.set(x.id,x);exec.set(x.id,[]);incoming.set(x.id,new Map())
   if(!Object.hasOwn(pins,x.type))issue(x.id,'当前目录不支持 '+x.type)
 }
 const spec=id=>{let t=map.get(id).type;return Object.hasOwn(pins,t)?pins[t]:null}
 for(const l of links){
   if(!obj(l)||![l.from,l.to,l.in,l.out].every(named)||!map.has(l.from)||!map.has(l.to))return stop('连线引用了无效编号或缺失节点')
   let key=JSON.stringify([l.from,l.to,l.in,l.out])
   if(seen.has(key))return stop('连线重复 '+l.from+' → '+l.to)
   seen.add(key)
   const a=spec(l.from)?.[2]?.[l.out],b=spec(l.to)?.[1]?.[l.in]
   if(!a||typeof a!=='string'||a!==b)issue(l.to,l.from+'.'+l.out+' → '+l.to+'.'+l.in+' 端口不匹配')
   if(a==='exec')exec.get(l.from).push(l.to)
   if(b!=='exec'&&incoming.get(l.to).has(l.in))issue(l.to,'同一数据口接了多条线 '+l.in)
   incoming.get(l.to).set(l.in,l.from)
 }
 const stack=nodes.filter(x=>spec(x.id)?.[0]&&spec(x.id)?.[5]==='Events'&&exec.get(x.id).length).map(x=>x.id)
 const dep=id=>[...incoming.get(id)].filter(([k])=>spec(id)?.[1]?.[k]!=='exec').map(([,a])=>a)
 while(stack.length){const id=stack.pop();if(res.reach.has(id))continue;res.reach.add(id);stack.push(...exec.get(id),...dep(id))}
 const visiting=new Set(),visited=new Set()
 function visit(id){
   if(visiting.has(id)){issue(id,'数据依赖形成回路');return}
   if(visited.has(id))return
   visiting.add(id);for(const a of dep(id))visit(a)
   visiting.delete(id);visited.add(id)
 }
 for(const x of nodes){
   visit(x.id)
   const type=spec(x.id)
   if(!type)continue
   const need=Object.hasOwn(req,x.type)?[...req[x.type]]:[]
   if(type[3].asset)need.push('asset')
   for(const k of need)if(!incoming.get(x.id).has(k)&&!(typeof x.params[k]==='string'&&x.params[k].trim()))issue(x.id,'缺少 '+k+' 输入或绑定')
 }
 res.nodes=nodes;res.links=links
 res.blocked=res.issues.filter(([id])=>res.reach.has(id))
 return res
}
function reason(s){
 const r=inspect(s)
 return r.error||(!r.reach.size?'请把触发事件的 next 接入执行路径':r.blocked.length?r.blocked[0].join(' · '):'')
}
lab({id:'graph',group:'运输与自动化',title:'工作流模板接线检查',intro:'粘贴游戏导出的 JSON，检查端口类型、缺失输入、数据回路与未接入节点。',
 source:[root+'WorkflowGraph.java',root+'WorkflowNodes.java','docs/43-telemetry-workflows.md'],
 note:'静态预检。端口来自本地 Java 定义，未连接卡片留在草稿。示例 demo_route 要在游戏内改绑。未校验真实设备 ID、扩展权限或服务器运行结果。坐标需为数字。',
 fields:{json:['工作流 JSON',template(0),'text',48000]},
 presets:['漏接运单号','端口类型错误','缺少航线','节点重名'].map((title,i)=>[title,{json:template(i+1)}]),
 stats:s=>{const r=inspect(s);return [['模板大小',r.bytes+' B'],['可达节点',r.reach.size+' / '+r.nodes.length],['连线',r.links.length+' 条'],['发现问题',r.error?1:r.issues.length]]},
 steps:[['解析模板',s=>inspect(s).error||'',s=>'版本与结构有效'],['追踪触发路径',s=>inspect(s).reach.size?'':'没有可达的触发事件或执行路径',s=>'可执行路径包含 '+inspect(s).reach.size+' 个节点'],['检查接线',reason,s=>'可达节点通过离线检查，请在游戏内确认设备绑定']],
 inspect
})
})();
