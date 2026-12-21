'use strict'
const labs=[], registry=new Map()
function lab(d){
  if(registry.has(d.id))throw Error('系统编号重复 '+d.id)
  registry.set(d.id,d);labs.push(d)
}
const copy=o=>JSON.parse(JSON.stringify(o))
function initial(d,p=0){
  const preset=p?d.presets[p-1]:null
  return {values:{...Object.fromEntries(Object.entries(d.fields).map(([k,f])=>[k,f[1]])),...preset?.[1]},at:preset?.[2]||0,p,logs:[],edited:false}
}
function formatValue(x){return typeof x==='boolean'?(x?'是':'否'):String(x)}
function diff(d,a,b){
  return Object.entries(d.fields).filter(([key])=>a[key]!==b[key]).map(([k,[label]])=>label+' '+formatValue(a[k])+' → '+formatValue(b[k]))
}
function log(h,title,text,changes=[],fail=false){
  h.logs=[{title,text,changes,fail},...h.logs].slice(0,45)
}
function runStep(d,h,act){
  const [title,check,apply]=act||d.steps[h.at]
  const err=check({...h.values})
  if(err){log(h,title,String(err),[],true);return false}
  const values={...h.values},msg=apply(values)
  const delta=diff(d,h.values,values)
  log(h,title,msg||'已完成',delta)
  h.values=values
  if(!act)h.at++
  else h.edited=true
  return true
}
function until(d,h,index=d.steps.length){
  while(h.at<index){if(!runStep(d,h))return false}
  return true
}
function problem(d,h){
  if(h.at>=d.steps.length)return ''
  return d.steps[h.at][1]({...h.values})||''
}
function audit(d){
  return [0,...d.presets.map((_,i)=>i+1)].map(p=>{
    const h=initial(d,p)
    const passed=until(d,h)
    return {p,good:passed===(p===0),at:h.at,reason:h.logs[0]?.text||''}
  })
}
function validFields(d,v){
  if(!v||typeof v!=='object'||Object.keys(v).length!==Object.keys(d.fields).length)return false
  return Object.entries(d.fields).every(([k,f])=>{
    const a=v[k]
    if(typeof a!==typeof f[1])return false
    if(f[2]==='text')return a.length<=f[3]
    if(Array.isArray(f[2]))return f[2].includes(a)
    if(typeof a==='boolean')return true
    return Number.isFinite(a)&&a>=f[2]&&a<=f[3]&&Math.abs((a-f[2])/f[4]-Math.round((a-f[2])/f[4]))<1e-5
  })
}
function validState(d,h){
  return !!d&&h&&Number.isInteger(h.at)&&h.at>=0&&h.at<=d.steps.length&&Number.isInteger(h.p)&&h.p>=0&&h.p<=d.presets.length&&validFields(d,h.values)&&Array.isArray(h.logs)&&h.logs.length<=45&&h.logs.every(x=>x&&typeof x.text==='string'&&typeof x.title==='string'&&Array.isArray(x.changes)&&x.changes.every(t=>typeof t==='string'))
}
globalThis.AstraEngine={labs,registry,initial,runStep,until,audit,validFields,validState,problem}
globalThis.lab=lab
