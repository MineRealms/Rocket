const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
process.chdir(path.join(__dirname,'..'))
global.window=global
require('../engine.js')
require('../assets/flight.js')
require('../assets/catalog.js')
for(const f of fs.readdirSync('systems'))if(f.endsWith('.js'))require('../systems/'+f)
const {labs,initial,until,runStep,validState,audit,registry}=AstraEngine
let issues=0,cases=0,n=0
for(const d of labs){
  const fail=(...reason)=>{issues++;console.error(d.id,...reason)}
  for(const f of d.source)if(process.env.ROCKET_SOURCE&&!fs.existsSync(path.join(process.env.ROCKET_SOURCE,f)))fail('missing',f)
  for(const {p,good,at,reason} of audit(d)){
    if(!good)fail('unexpected result',p,at,reason)
    cases++
    const h=initial(d,p)
    for(;;){
      if(!validState(d,h)){fail('invalid',p,h.at,Object.keys(d.fields).filter(k=>!AstraEngine.validFields({fields:{[k]:d.fields[k]}},{[k]:h.values[k]})));break}
      const clone=JSON.stringify(h)
      const stats=d.stats(h.values)
      if(JSON.stringify(stats).includes('NaN'))fail('stats',p)
      assert.equal(JSON.stringify(h),clone)
      for(const action of d.actions||[]){
        const a=JSON.parse(clone)
        if(runStep(d,a,action)&&!validState(d,a))fail('action',p,action[0])
      }
      n++
      if(h.at===d.steps.length||!runStep(d,h))break
    }
  }
}
function scenario(id,options={},idx=0){
  const d=registry.get(id),h=initial(d,idx)
  Object.assign(h.values,options)
  assert(validState(d,h),id)
  return {pass:until(d,h),state:h.values,at:h.at}
}
assert.equal(scenario('handoff',{h:99999}).pass,false)
assert.equal(scenario('handoff',{h:100000}).state.world,'轨道')
assert.equal(scenario('orbit-moon',{busy:true}).pass,false)
assert.equal(scenario('orbit-moon').state.phase,'地球轨道')
assert.equal(scenario('workflow',{cu:3}).state.result,0)
assert.equal(scenario('workflow',{cu:4}).state.result,4)
assert.equal(scenario('uplink',{amount:291}).pass,false)
assert.equal(scenario('stand',{lox:399}).state.fuel,200)
assert.equal(scenario('orbit-light',{x:32,y:8,z:32}).pass,true)
assert.equal(scenario('orbit-light',{x:32,y:9,z:32}).pass,false)
assert.equal(scenario('crew',{gas:1199}).state.cert,false)
assert.equal(scenario('planet-expedition',{distance:24}).pass,false)
assert.equal(scenario('planet-expedition',{drift:6}).state.cells,2)
const graph=JSON.parse(initial(registry.get('graph')).values.json)
graph.nodes.push({type:'math',id:'loop',x:20,y:0,params:{}})
graph.links.push({from:'loop',out:'value',to:'loop',in:'a'})
assert(scenario('graph',{json:JSON.stringify(graph)}).pass)
graph.links.push({from:'loop',out:'value',to:'order',in:'value'})
assert(!scenario('graph',{json:JSON.stringify(graph)}).pass)
for(const [,,, ,icon] of CATALOG.items)if(icon)assert(fs.existsSync(icon),icon)
for(const profile of Object.values(FLIGHTS)){
  assert.equal(profile.data.at(-1)[1],'LANDED')
  assert(profile.peak>=100000)
  assert.equal(profile.orbit,profile.v!=='P-01')
  assert(profile.data.every(row=>row[5]>=0&&row[6]<=profile.eu))
}
console.log(labs.length+' systems, '+cases+' cases, '+n+' states, '+issues+' issues.')
if(issues)process.exitCode=1
