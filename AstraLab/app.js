'use strict'
const $=q=>document.querySelector(q), app=$('#app'), dialog=$('#dialog')
const esc=s=>String(s??'').replace(/[&<>"']/g,m=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[m]))
const code=n=>String(n).padStart(2,'0'),count=labs.reduce((a,d)=>a+d.presets.length,0)
const memory=new Map(),prefix='immersive-astra.lab.v1.',hist=new Map()
let storage=true,current=null,working=null,tm,catFilter='all',filter='',view='home',invalid=false
const stamp=()=>new Date().toLocaleString('zh-CN',{hour12:false})
function notify(s){$('#toast').textContent=s;$('#toast').classList.add('show');clearTimeout(tm);tm=setTimeout(()=>$('#toast').classList.remove('show'),2600)}
function read(k,f=null){try{if(memory.has(k))return copy(memory.get(k));return JSON.parse(localStorage.getItem(prefix+k))??f}catch{return f}}
function status(){$('#saved').innerHTML=storage?'<i></i> 本机自动保存':'仅本次有效，请导出'}
function save(k,v){memory.set(k,copy(v));try{localStorage.setItem(prefix+k,JSON.stringify(v))}catch{storage=false;notify('本机存储不可用，请导出快照')}status()}
function state(d){const saved=read('s.'+d.id);return validState(d,saved)?saved:initial(d)}
function saveState(){save('s.'+current.id,working);save('last',current.id)}
function stack(){if(!hist.has(current.id))hist.set(current.id,[]);return hist.get(current.id)}
function remember(h=working){let a=stack();a.push(copy(h));if(a.length>40)a.shift()}
function presets(d){return ['标准场景',...d.presets.map(p=>p[0])]}
function nav(id){if(location.hash==='#'+id)render();else location.hash=id}
function getMatches(d,q){return [d.title,d.id,d.group,d.intro,...d.presets.map(p=>p[0]),...Object.values(d.fields).flatMap(f=>[f[0],...(Array.isArray(f[2])?f[2]:[])]),...d.steps.map(r=>r[0])].join(' ').toLowerCase().replace(/[\s-]/g,'').includes(q.toLowerCase().replace(/[\s-]/g,''))}
function search(placeholder){return '<label class="search"><svg viewBox="0 0 24 24" width="19" height="19" stroke="currentColor" fill="none" stroke-width="2"><circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/></svg><input type="search" placeholder="'+placeholder+'" aria-label="查找" autocomplete="off" id="query"><kbd>/</kbd></label>'}
const seen=d=>state(d).logs.length>0
function labLink(d,desc=true){
 const h=state(d),finished=h.at===d.steps.length
 return '<a class="sys" href="#lab/'+d.id+'"><div class="row"><b>'+esc(d.title)+'</b><span class="arr">↗</span></div>'+(desc?'<p>'+esc(d.intro)+'</p>':'')+'<small>'+(finished?'<em>已完成</em>':problem(d,h)?'<em class="warn">待排查</em>':h.logs.length?'<em>已保存</em>':'')+d.steps.length+' 步　·　'+d.presets.length+' 个故障场景</small></a>'
}
const listGroup=i=>labs.filter(d=>byGroup(d)===i)
function home(){
 const last=registry.get(read('last'))
 app.innerHTML='<section class="hero"><div><div class="kicker">IMMERSIVE ASTRA　 /　01—07</div><h1>玩法调试台</h1><p>从地面点火到深空远征，直接进入想测试的阶段。<br>'+labs.length+' 个独立系统　·　'+count+' 个故障场景　·　'+CATALOG.items.length+' 个物品条目</p><div class="tools"><a class="btn primary" href="#lab/'+(last?.id||'trajectory')+'">'+(last?'继续 · '+esc(last.title):'查看飞行轨迹')+'　→</a><a class="btn glass" href="#group/all">全部系统</a></div></div><small>S-0　 /　地球轨道</small></section>'+
 '<div class="row sectiontitle"><h2>玩法总览</h2>'+search('搜索系统、参数或故障，例如「缺氧」')+'</div><div id="results"></div>'
 $('#results').innerHTML=categories()
 $('#query').oninput=e=>{const q=e.target.value.trim();$('#results').innerHTML=q?systems(q,'all'):categories()}
}
function categories(){
 return '<div class="topics">'+groups.map(([name,subtitle,intro,img,hot,short],i)=>'<article class="topic"><a class="cover" href="#group/'+i+'"><img alt="" loading="lazy" src="'+gal+img+'"><span>'+code(i+1)+'</span></a><div class="topicbody"><a class="row" href="#group/'+i+'"><h2>'+name+'</h2><small>'+listGroup(i).length+' 个系统　→</small></a><p>'+intro+'</p><div class="tools"><a class="link" href="#lab/'+hot+'">'+short+' ↗</a><a class="subtle" href="#group/'+i+'">展开本组</a></div></div></article>').join('')+'</div>'
}
function systems(q,g){
 let rows=labs.filter(d=>(g==='all'||byGroup(d)===+g)&&getMatches(d,q))
 return rows.length?groups.map(([name,t,intro],i)=>{
   const found=rows.filter(d=>byGroup(d)===i)
   return found.length?'<section class="block"><div class="row"><h2><span class="mono">'+code(i+1)+'</span>　'+name+'</h2><small>'+found.length+' 个系统</small></div><p class="hint">'+intro+'</p><div class="cards">'+found.map(d=>labLink(d)).join('')+'</div></section>':''
 }).join(''):'<div class="empty">当前范围内没有匹配项。试试简短的设备名，或切换到全部系统。</div>'
}
function groupPage(g){
 if(!groups[g])g='all'
 app.innerHTML='<div class="row sectiontitle"><h1>系统目录</h1>'+search('搜索标题、步骤、参数、预设')+'</div><div class="tools tabs">'+['全部',...groups.map(a=>a[0])].map((n,i)=>'<a class="btn '+((i?String(i-1):'all')===g?'selected':'')+'" href="#group/'+(i?i-1:'all')+'">'+n+'</a>').join('')+'</div><div id="results">'+systems(filter,g)+'</div>'
 $('#query').value=filter
 $('#query').oninput=e=>{$('#results').innerHTML=systems(filter=e.target.value.trim(),g)}
}
function shelf(){
 const items=CATALOG.items
 app.innerHTML='<div class="row sectiontitle"><h1>物品库</h1>'+search('中文名或注册 ID')+'</div><p class="hint">共享物品目录收录 '+items.length+' 个 ID。选装要求来自目录定义，图标为同名材质参考。另列 NeoForge 拆分主控。</p><div class="tools tabs" id="itemtabs"></div><div id="itemlist"></div>'
 function show(){
   const q=$('#query').value.trim().toLowerCase()
   const cats=['all',...new Set(items.map(r=>r[0]))]
   $('#itemtabs').innerHTML=cats.map((k,i)=>'<button data-cat="'+i+'" class="'+(k===catFilter?'selected':'')+'">'+(i?k.replace(/^IA\s*·?\s*/,''):'全部')+'</button>').join('')
   $('#itemtabs').querySelectorAll('button').forEach(b=>b.onclick=()=>{catFilter=cats[b.dataset.cat];show()})
   const rows=items.filter(([g,k,n,m])=>(catFilter==='all'||catFilter===g)&&('immersiveastra:'+k+' '+n+' '+m+' '+(!n?'neoforge':'')).toLowerCase().includes(q))
   $('#itemlist').innerHTML='<p class="hint">'+rows.length+' 条记录　·　点击物品查看完整 ID 与关联实验</p><div class="items">'+rows.map(([g,k,n,m,p])=>'<button class="item" data-item="'+k+'">'+(p?'<img loading="lazy" alt="" src="'+esc(p)+'">':'<span class="cube">◇</span>')+'<span><b>'+esc(n||'NeoForge 独立主控')+'</b><small>'+esc(k)+'</small><small>'+esc(m)+'</small></span></button>').join('')+'</div>'
 }
 $('#query').oninput=show;show()
}
function modal(content){
 dialog.innerHTML='<form method="dialog"><button class="close" aria-label="关闭">×</button></form>'+content;dialog.showModal()
}
function itemInfo(k){
 const [cat,key,name,dep]=CATALOG.items.find(r=>r[1]===k)
 const tokens=(name||'').replace(/[A-Za-z0-9：· -]/g,'').match(/[\u4e00-\u9fa5]{2,}/g)||[]
 const terms=tokens.flatMap(w=>[...w].slice(1).map((_,i)=>w.slice(i,i+2)))
 const scores=labs.map(d=>[d,terms.reduce((n,t)=>n+(d.title.includes(t)?4:getMatches(d,t)?1:0),0)]).filter(x=>x[1]>0).sort((a,b)=>b[1]-a[1]).slice(0,5)
 modal('<div class="kicker">'+esc(cat)+'</div><h2>'+esc(name||'NeoForge 独立主控')+'</h2><code>immersiveastra:'+esc(key)+'</code><p>目录要求　'+esc(dep)+'</p><a class="link" target="_blank" href="'+base+'docs/creative-inventory.md">两版目录对照 ↗</a><h3>按名称匹配的系统</h3>'+(scores.map(([d])=>labLink(d,false)).join('')||'<a class="link" href="#group/all">浏览全部系统 →</a>'))
}
function fields(d,s){
 return Object.entries(d.fields).map(([key,[title,x,a,b,step,unit]])=>{
  const v=s[key],id='data-key="'+key+'" aria-label="'+esc(title)+'"'
  if(a==='text')return '<p class="hint">在此粘贴工作流 JSON，或读取游戏 astra-workflows 目录中的模板。内容保存在本机。</p><div class="tools"><button data-do="readgraph">读取文件</button><button data-do="savegraph">下载模板</button><input id="jsonfile" type="file" accept=".json" hidden></div><textarea spellcheck="false" maxlength="'+b+'" '+id+'>'+esc(v)+'</textarea><button data-do="pins">查询节点与端口</button>'
  let widget=typeof x==='boolean'?'<input type="checkbox" '+id+(v?' checked':'')+'/>':Array.isArray(a)?'<select '+id+'>'+a.map((t,i)=>'<option value="'+i+'"'+(t===v?' selected':'')+'>'+esc(t)+'</option>').join('')+'</select>':'<div class="num"><input type="number" '+id+' min="'+a+'" max="'+b+'" step="'+step+'" value="'+v+'"><small>'+esc(unit)+'</small></div>'
  return '<label class="field"><span>'+esc(title)+'</span>'+widget+'</label>'
 }).join('')
}
function toolbar(){
 const d=current,h=working
 return '<div class="tools" id="presets">'+presets(d).map((n,i)=>'<button data-preset="'+i+'" class="'+(h.p===i?'selected':'')+'">'+esc(n)+'</button>').join('')+'</div>'
}
function labPage(){
 const d=current,h=working,g=byGroup(d)
 app.innerHTML='<div class="crumb"><a href="#group/'+g+'">← '+d.group+'</a>　/　'+(d.trace?'Java 轨迹回放':'规则推演')+'</div>'+
 '<div class="row title"><h1>'+esc(d.title)+'</h1><div class="tools"><button data-do="undo" id="undo">↶ 撤销</button><button data-do="reset">重置场景</button><button data-do="snap">保存快照</button><button data-do="source">规则依据 ↗</button></div></div>'+
 '<p class="intro">'+esc(d.intro)+'</p>'+toolbar()+
 '<div class="bench"><div class="panel config"><div class="row head"><h3>场景参数</h3><button class="plain" data-do="baseline">对照标准值</button></div><div class="fieldlist">'+fields(d,h.values)+'</div></div>'+
 '<div class="column"><div class="panel test"><div class="row head"><h3>实时读数</h3><small id="stage"></small></div><div id="live"></div><div id="flow"></div><div id="runbox"></div><div id="extra"></div></div>'+
 '<div class="panel"><div class="row head"><h3>运行记录</h3><button class="plain" data-do="report">导出记录 ↓</button></div><div id="log"></div></div>'+
 '<div class="note"><b>模拟范围</b>　'+esc(d.note)+'</div></div></div>'
 document.querySelectorAll('[data-key]').forEach(input=>{
  input.oninput=()=>change(input)
  if(input.type==='number')input.required=true
  input.onchange=()=>{if(!input.checkValidity())input.reportValidity()}
 })
 if(d.inspect){
   $('#jsonfile').onchange=async e=>{
    const file=e.target.files[0]
    if(!file)return
    if(file.size>48000)return notify('模板文件太大，游戏上限为 36,000 字节')
    const json=await file.text()
   if(current!==d)return
    const next=initial(d);next.values.json=json;next.edited=true;storeRun(next)
   }
 }
 invalid=false
 refresh()
}
function refresh(skip=false){
 const d=current,h=working,done=h.at===d.steps.length,why=problem(d,h)
 $('#undo').disabled=!stack().length
 $('#stage').textContent=done?'本轮结束':'第 '+(h.at+1)+' / '+d.steps.length+' 步'
 $('#live').innerHTML='<div class="stats">'+d.stats(h.values).map(([k,v])=>'<div><small>'+esc(k)+'</small><b>'+esc(v)+'</b></div>').join('')+'</div>'+visual(d,h)
 if($('#dimmer'))$('#dimmer').onchange=e=>{
  const next=copy(h)
  const colors=e.target.value.slice(1).match(/../g)
  ;['red','green','blue'].forEach((k,i)=>next.values[k]=parseInt(colors[i],16))
  log(next,'调光预览',e.target.value,diff(d,h.values,next.values));storeRun(next)
 }
 const scrub=$('#scrub')
 if(scrub){
   scrub.oninput=()=>{const n=Number(scrub.value);const s={...h.values,time:n}
     $('#live .stats').innerHTML=d.stats(s).map(([k,v])=>'<div><small>'+esc(k)+'</small><b>'+esc(v)+'</b></div>').join('')
     const temp=document.createElement('div');temp.innerHTML=graph(d,s)
     for(const sel of ['.trace .row','.trace svg','.trace .hint','.trace .phases'])$('#live '+sel).replaceWith(temp.querySelector(sel))
     $('[data-key="time"]').value=n
   }
   scrub.onchange=()=>setField('time',Number(scrub.value))
 }
 if(skip)return
 $('#flow').innerHTML='<div class="row"><h3>执行步骤</h3><small>点击任一步，载入该步的标准起点</small></div><div class="steps">'+d.steps.map(([t],i)=>'<button title="从标准场景生成此步的起始状态，可撤销" class="'+(i===h.at?'now':i<h.at?'done':'')+'" data-jump="'+i+'"><span>'+(i<h.at?'✓':code(i+1))+'</span> '+esc(t)+'</button>').join('')+'</div>'
 $('#runbox').innerHTML='<div aria-live="polite" class="feedback '+(why||invalid?'bad':'')+'"><b>'+(invalid?'检查输入':done?'本轮已完成':why?'受阻 · '+esc(d.steps[h.at][0]):'可执行 · '+esc(d.steps[h.at][0]))+'</b><span>'+(invalid?'请修正标红的参数':done?esc(h.logs.find(x=>!x.fail)?.text||'查看下方记录'):why?esc(why):'当前步骤的检查已通过')+'</span></div><div class="tools"><button class="primary" data-do="'+(done?'reset':'step')+'">'+(done?'重新开始':'单步执行 →')+'</button>'+(!done?'<button data-do="run">运行到结束或受阻</button>':'')+'<button class="plain" data-do="audit">检查本系统</button></div>'
 $('#extra').innerHTML=d.actions?.length?'<div class="extra"><h3>现场操作</h3><div class="tools">'+d.actions.map(([t],i)=>'<button data-act="'+i+'">'+esc(t)+'</button>').join('')+'</div></div>':''
 $('#log').innerHTML=h.logs.length?h.logs.map(l=>'<div class="logline '+(l.fail?'warn':'')+'"><b>'+esc(l.title)+'</b><div>'+esc(l.text)+(l.changes.length?'<small>'+l.changes.map(esc).join('　')+'</small>':'')+'</div></div>').join(''):'<p class="hint">单步执行或更改参数后，这里会记录结果和资源变化。</p>'
}
function change(el){
 const k=el.dataset.key,f=current.fields[k],v=el.type==='checkbox'?el.checked:el.type==='textarea'?el.value:Array.isArray(f[2])?f[2][Number(el.value)]:el.valueAsNumber
 if(!el.checkValidity()||v==null||typeof v==='number'&&!Number.isFinite(v)){
   invalid=true;el.classList.add('invalid');refresh();return
 }
 el.classList.remove('invalid')
 invalid=!!$('.invalid')
 if(working.values[k]===v){refresh();return}
 setField(k,v,el)
}
function setField(k,v,el=null){
 const d=current,h=working
 if(d.trace&&k==='time')v=Math.min(v,d.trace(h.values).data.at(-1)[0])
 const before=h.values[k]
 if(!el||el!==window.lastEdited||Date.now()-(window.lastEditTime||0)>1400||!['number','textarea'].includes(el.type))remember()
 window.lastEdited=el;window.lastEditTime=Date.now()
 h.values[k]=v;h.edited=true
 if(d.inspect){h.at=0;h.logs=[];saveState();refresh();return}
 if(d.trace&&k==='profile'){h.values.time=0;h.at=0}
 if(d.trace&&k==='time'){
  const point=d.trace(h.values).data.find(a=>a[0]>=v)||d.trace(h.values).data.at(-1)
  h.at=({COUNTDOWN:0,IGNITION:0,ASCENT1:1,SEPARATION:1,ASCENT2:1,COAST:point[4]<0?3:2,ORBIT:3,DEORBIT:3,REENTRY:4,PARACHUTE:4,LANDED:5})[point[1]]??0
  if(h.at===1&&point[2]>=100000)h.at=2
 }
 const line=d.fields[k][0]
 log(h,'修改参数',line+'　'+formatValue(before)+' → '+formatValue(v))
 if(!el||d.trace){$('input[data-key="time"]').value=h.values.time}
 saveState();refresh()
}
function storeRun(next,rec=true){
 if(rec)remember()
 working=next
 window.lastEdited=null
 saveState();labPage()
}
function auditRows(d){
 return '<div class="audit">'+audit(d).map(({p,good,at,reason})=>'<button data-load="'+d.id+'/'+p+'"><span class="'+(good?'mint':'warn')+'">'+(good?'✓':'!')+'</span><span>'+esc(presets(d)[p])+'</span><span>'+esc(d.steps[at]?.[0]||'完成')+'</span><small>'+esc(reason)+'</small></button>').join('')+'</div>'
}
function checks(){
 let failed=0
 const rows=labs.map(d=>{const tests=audit(d),miss=tests.filter(t=>!t.good).length;failed+=miss;return '<details><summary><b>'+esc(d.title)+'</b>　<small>'+d.group+'</small><span class="'+(miss?'warn':'mint')+'">'+(tests.length-miss)+' / '+tests.length+'</span></summary>'+auditRows(d)+'</details>'}).join('')
 app.innerHTML='<div class="row sectiontitle"><h1>场景自检</h1><button data-do="rerun">重新运行</button></div><p class="intro">'+(labs.length+count-failed)+' / '+(labs.length+count)+' 次结果符合预期。标准流程应完成，故障场景应受阻。仅检查网页规则，独立于已保存进度。</p><p class="hint">展开查看阻断步骤与原因。点选案例会载入对应场景，可撤销。</p>'+rows
}
function loadCase(id,p){
 if(dialog.open)dialog.close()
 const d=registry.get(id)
 if(!d||!Number.isInteger(p)||p<0||p>d.presets.length)return
 current=d;working=state(d);remember();working=initial(d,p);saveState()
 nav('lab/'+id)
}
function comparison(d,ref,h){
 const rows=Object.entries(d.fields).filter(([k])=>ref.values[k]!==h.values[k])
 return '<h3>参数差异</h3>'+(rows.length?'<div class="audit">'+rows.map(([k,f])=>'<div><span>'+esc(f[0])+'</span><s>'+esc(formatValue(ref.values[k]))+'</s><b>'+esc(formatValue(h.values[k]))+'</b></div>').join('')+'</div>':'<p>参数一致</p>')+'<p class="hint">执行位置　'+esc(d.steps[ref.at]?.[0]||'完成')+' → '+esc(d.steps[h.at]?.[0]||'完成')+'</p>'
}
function sources(d){
 modal('<div class="kicker">FORGE 1.20.1　 /　'+esc(CATALOG.revision)+'</div><h2>'+esc(d.title)+'</h2><p>'+esc(d.note)+'</p><h3>规则来源</h3>'+d.source.map(f=>'<a target="_blank" class="ref" href="'+base+encodeURI(f)+'">'+esc(f.split('/').at(-1))+' ↗<small>'+esc(f)+'</small></a>').join('')+'<p class="hint">来源链接指向 GitHub 上对应版本的 Rocket 代码与文档，需要联网查看。修改实验参数只影响当前调试台。</p>')
}
function snaps(){return read('book',[]).filter(x=>x&&typeof x.name==='string'&&validState(registry.get(x.id),x.state))}
function snapshot(){
 const d=current,h=working
 modal('<h2>保存现场快照</h2><p>'+esc(d.title)+'　/　'+esc(d.steps[h.at]?.[0]||'已完成')+'</p><label class="field">快照名称<input id="snapname" maxlength="64" value="'+esc(presets(d)[h.p]+' · '+stamp())+'"></label><div class="tools"><button class="primary" id="accept">保存到本机</button><button data-do="report">导出为文件</button></div>')
 $('#snapname').select()
 $('#accept').onclick=()=>{let title=$('#snapname').value.trim();if(!title)return notify('请填写名称');save('book',[{id:d.id,name:title,date:stamp(),state:copy(h)},...snaps()]);dialog.close();notify('已保存，可在「我的快照」对比或恢复')}
 $('#snapname').onkeydown=e=>{if(e.key==='Enter')$('#accept').click()}
}
function download(name,items){
 const a=document.createElement('a')
 a.href=URL.createObjectURL(new Blob([JSON.stringify({format:'AstraLab/1',revision:CATALOG.revision,items},null,2)],{type:'application/json'}))
 a.download='AstraLab-'+name+'.json';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),3000)
}
function saves(){
 const list=snaps()
 app.innerHTML='<div class="row sectiontitle"><h1>我的快照</h1><div class="tools"><button id="export" '+(list.length?'':'disabled')+'>全部导出</button><button id="import">导入快照</button><input hidden type="file" accept=".json" id="file"></div></div><p class="hint">快照包含单个系统的参数、执行位置和最近 45 条记录。导入时保留现有快照。更换浏览器或移动目录前请先导出。</p><div class="cards">'+list.map((x,i)=>'<div class="panel"><small>'+esc(registry.get(x.id).title)+'　/　'+esc(x.date)+'</small><h3>'+esc(x.name)+'</h3><div class="tools"><button data-restore="'+i+'" class="primary">恢复</button><button data-diff="'+i+'">对比当前</button><button data-remove="'+i+'">删除</button></div></div>').join('')+'</div>'+(list.length?'':'<p class="empty">在任一实验台选择「保存快照」，就能在这里对比和恢复。</p>')+'<h2>各系统的自动保存</h2><div class="cards">'+(labs.filter(seen).map(d=>labLink(d,false)).join('')||'<a class="link" href="#group/all">选择第一个实验 →</a>')+'</div>'
 $('#export').onclick=()=>download('backup',list)
 $('#import').onclick=()=>$('#file').click()
 $('#file').onchange=async e=>{
  try{
   const f=e.target.files[0]
   if(!f)return
   if(f.size>16000000)throw Error()
   const data=JSON.parse(await f.text())
   if(data.format!=='AstraLab/1'||!Array.isArray(data.items)||!data.items.length||data.items.some(x=>!x||typeof x.name!=='string'||x.name.length>200||!validState(registry.get(x.id),x.state)))throw Error()
   save('book',[...data.items.map(x=>({id:x.id,name:x.name,date:stamp(),state:x.state})),...snaps()])
   saves();notify('已导入 '+data.items.length+' 份快照'+(data.revision===CATALOG.revision?'':'，来自其他版本'))
  }catch{notify('文件格式或参数与当前版本不匹配，原记录已保留')}
 }
}
function render(){
 if(dialog.open)dialog.close()
 dialog.replaceChildren()
 invalid=false;filter=''
 const [route,id]=location.hash.slice(1).split('/')
 view=route||'home';current=null
 document.querySelectorAll('nav a').forEach(a=>a.classList.toggle('active',a.hash.split('/')[0]==='#'+(view==='lab'?'group':view)))
 if(view==='lab'&&registry.has(id)){
   current=registry.get(id);working=state(current);save('last',id);labPage()
 }else if(view==='group')groupPage(id)
 else if(view==='items')shelf()
 else if(view==='checks')checks()
 else if(view==='saves')saves()
 else home()
 document.title=(current?.title||'玩法调试台')+' · 沉浸式火箭'
 window.scrollTo(0,0)
}
document.addEventListener('click',e=>{
 const t=e.target.closest('button')
 if(!t||t.disabled)return
 const a=t.dataset,d=current,h=working
 if('item' in a)return itemInfo(a.item)
 if('load' in a){let [id,p]=a.load.split('/');return loadCase(id,+p)}
 if('restore' in a){
   const x=snaps()[a.restore];current=registry.get(x.id);working=state(current);remember();working=x.state;saveState();nav('lab/'+x.id);return
 }
 if('diff' in a){const x=snaps()[a.diff],sys=registry.get(x.id);return modal('<h2>'+esc(x.name)+' → 当前</h2>'+comparison(sys,x.state,state(sys)))}
 if('remove' in a){
   const list=snaps();modal('<h2>删除这份快照？</h2><p>'+esc(list[a.remove].name)+'</p><button id="delete">确认删除</button>')
   $('#delete').onclick=()=>{list.splice(+a.remove,1);save('book',list);dialog.close();saves()};return
 }
 if(a.do==='rerun')return checks()
 if(!d)return
 if(a.do==='readgraph')return $('#jsonfile').click()
 if(a.do==='savegraph'){
   if(d.inspect(h.values).error)return notify('请先修复 JSON 格式问题')
   const file=document.createElement('a');file.href=URL.createObjectURL(new Blob([h.values.json],{type:'application/json'}));file.download='astra-workflow.json';file.click();setTimeout(()=>URL.revokeObjectURL(file.href),2000);return
 }
 if(a.do==='pins')return modal('<h2>节点与端口</h2>'+Object.entries(CATALOG.nodes).map(([id,[title,ins,outs,params,def]])=>'<details><summary>'+esc(title)+'　'+esc(id)+'</summary><div class="spec">'+[['输入',ins],['输出',outs],['参数',params]].map(([t,o])=>'<p>'+t+'　'+esc(Object.entries(o).map(k=>k.join(' · ')).join('，')||'无')+'</p>').join('')+(def?'<p>默认值　'+esc(def)+'</p>':'')+'</div></details>').join(''))
 if(a.do==='source')return sources(d)
 if(a.do==='baseline')return modal('<h2>标准值 → 当前</h2>'+comparison(d,initial(d),h))
 if(a.do==='audit')return modal('<h2>本系统自检</h2><p>点选一行载入场景，原进度可撤销。</p>'+auditRows(d))
 if(a.do==='undo')return storeRun(stack().pop(),false)
 if(a.do==='reset'||'preset' in a)return storeRun(initial(d,a.do==='reset'?h.p:+a.preset))
 if('jump' in a){
   const next=initial(d);until(d,next,+a.jump);log(next,'载入起点','已用标准参数准备「'+d.steps[next.at][0]+'」');return storeRun(next)
 }
 if(invalid){notify('请先修正输入框中的数值');return}
 if(a.do==='snap')return snapshot()
 if(a.do==='report')return download(d.id,[{id:d.id,name:$('#snapname')?.value||d.title,date:stamp(),state:h}])
 if('time' in a)return setField('time',+a.time)
 if(a.do==='run'||a.do==='step'||'act' in a){
   const next=copy(h)
   if(a.do==='run')until(d,next)
   else runStep(d,next,d.actions?.[a.act])
   if(!validState(d,next)){notify('计算值超出允许范围，请调整参数后再试');return}
   storeRun(next)
   if('act' in a)notify(next.logs[0].text)
 }
})
window.addEventListener('hashchange',render)
window.addEventListener('keydown',e=>{
 if(dialog.open||/INPUT|SELECT|TEXTAREA/.test(e.target.tagName))return
 if(e.key==='/'&&$('#query')){e.preventDefault();$('#query').focus()}
 if(e.ctrlKey&&e.key==='z'&&current){e.preventDefault();$('#undo').click()}
})
$('#rev').textContent=CATALOG.revision
status();render()
