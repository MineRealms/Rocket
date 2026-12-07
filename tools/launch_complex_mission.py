"""Observe a real, unaccelerated mission on the isolated GT validation site."""
import json
import sys
import time
from launch_complex_suite import operate, capture, ROOT, GAME
import spacecraft_probe as craft

craft.GAME=GAME
report=ROOT/'.local-cache/launch-complex-mission.json'
events=[]
last=None
deadline=time.monotonic()+1200
returned=False
try:
    while time.monotonic()<deadline:
        state=operate()
        state.pop('fits',None)
        phase=state.get('phase')
        state['at']=time.time()
        events.append(state)
        report.write_text(json.dumps({'events':events,'complete':phase=='LANDED'},indent=2)+'\n','utf-8')
        if phase!=last:
            print(json.dumps({k:state.get(k) for k in ('phase','dimension','rocket','parts','health','transfer','serverTickMs')}),flush=True)
            if phase in ('ASCENT1','ASCENT2','ASCENT3'):
                craft.camera('assembly')
            elif phase in ('ORBIT','REENTRY','CHUTES','LANDED'):
                craft.camera('orbit' if phase=='ORBIT' else 'recovery')
            if phase in ('ASCENT1','SEPARATION12','SEPARATION23','ORBIT','REENTRY','CHUTES','LANDED'):
                capture(phase.lower())
            last=phase
        if phase=='ORBIT' and not returned:
            operate('cabin-check')
            time.sleep(10)
            assert operate()['health']>=19.9,'Survival crew lost health in the sealed cabin'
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
