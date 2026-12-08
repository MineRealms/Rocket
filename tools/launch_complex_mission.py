"""Observe a real, unaccelerated mission on the isolated GT validation site."""
import json
import sys
import time
from launch_complex_suite import operate, capture, client, ROOT, GAME
import spacecraft_probe as craft
import shaderpack_capture_suite as shaders
from launch_debris_trace import server

craft.GAME=GAME
report=ROOT/'.local-cache/launch-complex-mission.json'
events=[]
last=None
deadline=time.monotonic()+1200
returned=False

def graphics():
    return client('''
var j=new com.google.gson.JsonObject();
j.addProperty("adoptions",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.preparedAdoptions());
j.addProperty("transfers",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.completedTransfers());
j.addProperty("installMs",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.lastInstallMillis());
j.addProperty("respawnMs",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.lastRespawnMillis());
j.addProperty("historyEpoch",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.cameraHistoryEpoch());
j.addProperty("historyRebases",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.cameraHistoryRebases());
j.addProperty("uniformRegistrations",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.uniformRegistrations());
j.addProperty("audio",cn.minerealms.ImmersiveAstra.client.rocket.RocketAudio.status());
for(var m:c.level.getClass().getMethods())if(m.getParameterCount()==0&&m.getReturnType()==net.minecraft.client.renderer.DimensionSpecialEffects.class){j.addProperty("sky",m.invoke(c.level).getClass().getName());break;}
reply.complete(j.toString());
''')

try:
    while time.monotonic()<deadline:
        state=operate()
        state.pop('fits',None)
        phase=state.get('phase')
        state['at']=time.time()
        events.append(state)
        report.write_text(json.dumps({'events':events,'complete':phase=='LANDED'},indent=2)+'\n','utf-8')
        if phase!=last:
            state['graphics']=graphics()
            state['shader']=shaders.snapshot()
            print(json.dumps({k:state.get(k) for k in ('phase','dimension','rocket','parts','health','transfer','serverTickMs')}),flush=True)
            if phase in ('ASCENT1','ASCENT2'):
                craft.camera('assembly')
            elif phase=='ASCENT3':
                craft.camera('sla')
            elif phase in ('ORBIT','REENTRY','CHUTES','LANDED'):
                craft.camera('orbit' if phase=='ORBIT' else 'recovery')
            if phase in ('ASCENT1','ASCENT2','ASCENT3','SEPARATION12','SEPARATION23','ORBIT','REENTRY','CHUTES','LANDED'):
                capture(phase.lower())
            last=phase
        if phase=='ORBIT' and not returned:
            operate('cabin-check')
            time.sleep(10)
            assert operate()['health']>=19.9,'Survival crew lost health in the sealed cabin'
            server('((net.minecraft.server.level.ServerLevel)p.level()).setDayTime(18000);reply.complete("orbit night");')
            time.sleep(2)
            capture('orbit-oculus-midnight')
            shaders.toggle(False)
            time.sleep(2)
            capture('orbit-vanilla-midnight')
            state['vanillaShader']=shaders.snapshot()
            shaders.toggle(True)
            operate('deorbit')
            returned=True
        if phase=='LANDED':
            assert returned,'No orbit/return observed'
            assert state['dimension']=='minecraft:overworld',state
            assert state['health']>0,'Crew did not survive'
            print('GT launch, GCYR orbit, cabin environment and return completed',flush=True)
            break
        time.sleep(2)
    else:
        raise TimeoutError('Mission did not finish within 20 minutes')
except BaseException as error:
    print(str(error),file=sys.stderr,flush=True)
    raise
