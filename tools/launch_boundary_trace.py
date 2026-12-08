"""Run only the final ascent/staging fixture on the isolated validation save."""
import json
import time

from launch_complex_suite import ROOT, operate, client, capture
from launch_debris_trace import server


def graphics():
    return client('''
var j=new com.google.gson.JsonObject();
j.addProperty("adoptions",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.preparedAdoptions());
j.addProperty("transfers",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.completedTransfers());
j.addProperty("respawnMs",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.lastRespawnMillis());
j.addProperty("historyEpoch",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.cameraHistoryEpoch());
j.addProperty("historyRebases",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.cameraHistoryRebases());
j.addProperty("uniformRegistrations",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.uniformRegistrations());
reply.complete(j.toString());
''')


def main():
    initial=graphics()
    report=ROOT/'.local-cache/boundary-staging-validation.json'
    report.write_text(json.dumps({'result':'RUNNING','initial':initial},indent=2)+'\n','utf-8')
    print(server('''
if(!(p.getVehicle() instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity r)||!r.isPrimaryCraft()||!p.level().dimension().location().toString().equals("minecraft:overworld"))throw new IllegalStateException("Board the primary Overworld rocket first");
cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.logout(p);
var type=r.getClass();
var padField=type.getDeclaredField("padY");padField.setAccessible(true);double padY=((Number)padField.get(r)).doubleValue();
double altitude=cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude;
double target=padY+7900.0/Math.max(100,altitude-100)*Math.max(100,altitude-160-padY);
var values=new java.util.LinkedHashMap<String,Object>();
values.put("phase",cn.minerealms.ImmersiveAstra.rocket.MissionPhase.ASCENT3);values.put("phaseTicks",2400);
values.put("parts",cn.minerealms.ImmersiveAstra.rocket.RocketParts.S3|cn.minerealms.ImmersiveAstra.rocket.RocketParts.IU|cn.minerealms.ImmersiveAstra.rocket.RocketParts.ADAPTER|cn.minerealms.ImmersiveAstra.rocket.RocketParts.PANELS|cn.minerealms.ImmersiveAstra.rocket.RocketParts.CSM);
values.put("phaseStartY",target-280.0);values.put("pitch",0f);values.put("yaw",0f);values.put("roll",0f);values.put("transferFrozen",false);values.put("driver",p.getUUID());
values.put("destinationOverride",java.util.stream.StreamSupport.stream(s.getAllLevels().spliterator(),false).filter(l->l.dimension().location().toString().equals("gcyr:overworld_orbit")).findFirst().orElseThrow().dimension());
for(var entry:values.entrySet()){var f=type.getDeclaredField(entry.getKey());f.setAccessible(true);f.set(r,entry.getValue());}
r.seat();r.setNoGravity(false);r.setPos(r.getX(),target-40,r.getZ());r.setDeltaMovement(new net.minecraft.world.phys.Vec3(0,.1,0));
var sync=type.getDeclaredMethod("sync");sync.setAccessible(true);sync.invoke(r);
var rows=new com.google.gson.JsonArray();
System.setProperty("immersiveastra.test.boundary.rows","[]");
String[] last={""};int[] ticks={0};
java.util.function.Consumer<net.minecraftforge.event.TickEvent.ServerTickEvent>[] watcher=new java.util.function.Consumer[1];
watcher[0]=event->{
  if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
  if(++ticks[0]>1800){net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(watcher[0]);return;}
  var crew=s.getPlayerList().getPlayers().stream().filter(candidate->candidate.getUUID().equals(p.getUUID())).findFirst().orElse(null);
  if(crew==null||!(crew.getVehicle() instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity craft))return;
  String phase=craft.phase().name();String status=cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.status(crew);
  String state=phase+"|"+status.split("; client=")[0];
  if(!state.equals(last[0])){
   var row=new com.google.gson.JsonObject();row.addProperty("phase",phase);row.addProperty("status",status);row.addProperty("prepare",craft.canPrepareBoundary());row.addProperty("cross",craft.canCrossBoundary());
   row.addProperty("dimension",crew.level().dimension().location().toString());row.addProperty("rocket",craft.getUUID().toString());row.addProperty("flight",craft.flightId().toString());row.addProperty("tick",crew.level().getGameTime());row.addProperty("parts",craft.parts());rows.add(row);
   System.setProperty("immersiveastra.test.boundary.rows",rows.toString());last[0]=state;
  }
  if(phase.equals("ORBIT"))net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(watcher[0]);
};
net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,false,net.minecraftforge.event.TickEvent.ServerTickEvent.class,watcher[0]);reply.complete("final-stage fixture armed");
'''))
    captured=False
    deadline=time.monotonic()+100
    while time.monotonic()<deadline:
        state=operate()
        if not captured and state.get('phase')=='ASCENT3':
            print(capture('ascent3-boundary-plume'),flush=True)
            captured=True
        if state.get('phase')=='ORBIT':
            break
        time.sleep(1)
    else:
        raise TimeoutError('Final-stage fixture did not reach orbit')
    time.sleep(2)
    rows=json.loads(server('reply.complete(System.getProperty("immersiveastra.test.boundary.rows"));'))
    final=graphics()
    required={'ASCENT3','THIRD_STAGE_COAST','SLA_DEPLOY','CSM_SEPARATION'}
    preparing=[r for r in rows if r['phase'] in required]
    assert {r['phase'] for r in preparing}==required,rows
    sessions={r['status'].split('; id=')[1].split(';')[0] for r in preparing if '; id=' in r['status']}
    assert len(sessions)==1,rows
    assert all(r['prepare'] and not r['cross'] and r['dimension']=='minecraft:overworld' for r in preparing),rows
    assert len({r['rocket'] for r in rows})==1 and len({r['flight'] for r in rows})==1,rows
    assert final['adoptions']==initial['adoptions']+1 and final['transfers']==initial['transfers']+1,(initial,final)
    assert final['historyEpoch']==initial['historyEpoch'],(initial,final)
    assert final['uniformRegistrations']==initial['uniformRegistrations'],(initial,final)
    assert state['dimension']=='gcyr:overworld_orbit' and state['parts']==2944,state
    result={'result':'PASS','fixture':'final ascent only; no accelerated server ticks','initial':initial,'final':final,'rows':rows}
    report.write_text(json.dumps(result,indent=2)+'\n','utf-8')
    print(json.dumps(result,indent=2),flush=True)


if __name__=='__main__':
    main()
