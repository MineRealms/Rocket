"""Check real entity tracking and persisted fragment expiry in the isolated profile."""
import json
import time

from launch_complex_suite import ROOT, operate
from flight_runtime_suite import execute
from srg_probe import srg


def server(code):
    return execute(srg('''
var s=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
if(!System.getProperty("user.dir").replace('\\\\','/').endsWith("/.local-cache/gcyr-client"))throw new IllegalStateException("Isolated profile required");
var reply=new java.util.concurrent.CompletableFuture<String>();
Runnable task=()->{try{var level=s.overworld();var p=s.getPlayerList().getPlayers().get(0);@CODE@}catch(Throwable e){reply.completeExceptionally(e);}};
if(s.isSameThread())task.run();else s.execute(task);
return reply.get(30,java.util.concurrent.TimeUnit.SECONDS);
'''.replace('@CODE@', code)))


def snapshot():
    return server('''
var field=cn.minerealms.ImmersiveAstra.rocket.RocketDebrisCleanup.class.getDeclaredField("FRAGMENTS");field.setAccessible(true);
var fragments=(java.util.Map<?,?>)field.get(null);var result=new com.google.gson.JsonObject();
var rows=new com.google.gson.JsonArray();
for(String id:System.getProperty("immersiveastra.test.debris.ids").split(",")){
 var uuid=java.util.UUID.fromString(id);var row=new com.google.gson.JsonObject();var entity=level.getEntity(uuid);
 row.addProperty("id",id);row.addProperty("present",entity!=null);var state=fragments.get(uuid);
 if(state!=null){var observers=state.getClass().getDeclaredField("observers");observers.setAccessible(true);
  var since=state.getClass().getDeclaredField("unobservedSince");since.setAccessible(true);
  row.addProperty("observers",((java.util.Set<?>)observers.get(state)).size());row.addProperty("since",since.getLong(state));}
 rows.add(row);
}
result.add("fragments",rows);result.addProperty("tick",level.getGameTime());
result.addProperty("primary",level.getEntity(java.util.UUID.fromString(System.getProperty("immersiveastra.test.debris.primary")))!=null);
reply.complete(result.toString());
''')


def main():
    assert operate()['vehicle']=='null'
    samples=[]
    try:
        server('''
level.setChunkForced(6,6,true);
var primary=new cn.minerealms.ImmersiveAstra.rocket.RocketEntity(cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ROCKET.get(),level);primary.setPos(104,300,104);primary.initializePad(178.9);level.addFreshEntity(primary);
System.setProperty("immersiveastra.test.debris.primary",primary.getUUID().toString());
var detach=primary.getClass().getDeclaredMethod("detach",int.class,net.minecraft.world.phys.Vec3.class);detach.setAccessible(true);
for(int mask:new int[]{1,2,4,8,65536})detach.invoke(primary,mask,net.minecraft.world.phys.Vec3.ZERO);
var ids=new java.util.ArrayList<String>();
for(var e:level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.rocket.RocketEntity.class,primary.getBoundingBox().inflate(160)))if(e.phase()==cn.minerealms.ImmersiveAstra.rocket.MissionPhase.DEBRIS&&e.flightId().equals(primary.flightId()))ids.add(e.getUUID().toString());
if(ids.size()!=5)throw new IllegalStateException("Expected five detached parts, got "+ids.size());
System.setProperty("immersiveastra.test.debris.ids",String.join(",",ids));
p.teleportTo(level,104,300,130,180,0);p.getAbilities().flying=true;p.onUpdateAbilities();reply.complete("detached");
''')
        time.sleep(3)
        observed=snapshot();samples.append(observed)
        assert all(r['observers']>0 for r in observed['fragments']),observed
        server('p.teleportTo(level,640,300,-640,0,0);reply.complete("away");')
        time.sleep(10)
        absent=snapshot();samples.append(absent)
        assert all(r.get('observers')==0 and r.get('since',-1)>=0 for r in absent['fragments']),absent
        server('p.teleportTo(level,104,300,130,180,0);reply.complete("returned");')
        time.sleep(24)
        reset=snapshot();samples.append(reset)
        assert reset['primary'] and all(r['present'] and r.get('since')==-1 for r in reset['fragments']),reset
        server('p.teleportTo(level,640,300,-640,0,0);reply.complete("away again");')
        time.sleep(32)
        expired=snapshot();samples.append(expired)
        assert expired['primary'] and all(not r['present'] for r in expired['fragments']),expired
        persisted=server('''
var e=new cn.minerealms.ImmersiveAstra.rocket.RocketEntity(cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ROCKET.get(),level);
var phase=e.getClass().getDeclaredField("phase");phase.setAccessible(true);phase.set(e,cn.minerealms.ImmersiveAstra.rocket.MissionPhase.DEBRIS);
e.setPos(104,300,104);((net.minecraft.nbt.CompoundTag)e.getClass().getMethod("getPersistentData").invoke(e)).putLong("immersiveastra:debris_unobserved_since",level.getGameTime()-650);
var tag=new net.minecraft.nbt.CompoundTag();e.saveWithoutId(tag);
var reloaded=new cn.minerealms.ImmersiveAstra.rocket.RocketEntity(cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ROCKET.get(),level);net.minecraft.world.entity.Entity.class.getMethod("m_20258_",net.minecraft.nbt.CompoundTag.class).invoke(reloaded,tag);
boolean joined=level.addFreshEntity(reloaded);
if(joined||!reloaded.isRemoved())throw new IllegalStateException("Expired saved fragment rejoined");
reply.complete("saved fragment rejected before tracking");
''')
        result={'result':'PASS','samples':samples,'persistence':persisted}
        (ROOT/'.local-cache/debris-cleanup-validation.json').write_text(json.dumps(result,indent=2)+'\n','utf-8')
        print(json.dumps(result,indent=2),flush=True)
    finally:
        server('''
String id=System.getProperty("immersiveastra.test.debris.primary","");
if(!id.isEmpty()){var primary=level.getEntity(java.util.UUID.fromString(id));if(primary!=null)primary.discard();}
level.setChunkForced(6,6,false);p.teleportTo(level,110,268,-90,35,0);reply.complete("restored");
''')


if __name__=='__main__':
    main()
