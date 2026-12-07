"""Exercise the independent transfer using explicit coast/reentry fixtures on the test save."""
import argparse
import json
from pathlib import Path
import time
import sys

from spacecraft_probe import ROOT, client, camera, capture, request
from srg_probe import srg


def probe(action="state"):
    response = request("exec", {"code": srg((ROOT / "tools/probes/independent_flight.java").read_text()), "args": [action]})
    if not response.get("ok"):
        raise RuntimeError(json.dumps(response, ensure_ascii=False))
    result = response["result"]["result"].rsplit("  [", 1)[0]
    return json.loads(result) if result.startswith("{") else result


def snapshot():
    return client('''
com.google.gson.JsonObject j=new com.google.gson.JsonObject();
j.addProperty("dimension",c.level.dimension().location().toString());
j.addProperty("screen",c.screen==null?"none":c.screen.getClass().getName());
j.addProperty("completed",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.completedTransfers());
j.addProperty("installMs",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.lastInstallMillis());
j.addProperty("preparedAdoptions",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff.preparedAdoptions());
j.addProperty("frameHandoffs",cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier.frameHandoffs());
j.addProperty("fallbackFlushes",cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier.fallbackFlushes());
j.addProperty("peakPacketTasks",cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier.peakTasks());
j.addProperty("cameraHistoryRebases",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.cameraHistoryRebases());
j.addProperty("visualDayTime",cn.minerealms.ImmersiveAstra.client.render.AtmosphereRenderer.visualDayTime());
j.addProperty("preparedScene",cn.minerealms.ImmersiveAstra.client.flight.PreparedFlightScene.status());
j.addProperty("h",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState.altitude(1));
j.addProperty("cameraH",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.altitude());
j.addProperty("terrainPatchReuses",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.terrainPatchReuses());
j.addProperty("fps",c.getFps());
j.addProperty("pauseOnLostFocus",c.options.pauseOnLostFocus);
try{
    Class iris=Class.forName("net.irisshaders.iris.Iris");
    Object manager=iris.getMethod("getPipelineManager").invoke(null);
    Object pipeline=manager.getClass().getMethod("getPipelineNullable").invoke(manager);
    Object dimension=iris.getMethod("getCurrentDimension").invoke(null);
    Object shared=Class.forName("net.irisshaders.iris.shaderpack.DimensionId").getField("OVERWORLD").get(null);
    j.addProperty("pipeline",System.identityHashCode(pipeline));
    j.addProperty("sharedPipelineDimension",dimension==shared);
}catch(ReflectiveOperationException absent){j.addProperty("pipeline",0);}
if(c.player.getVehicle()!=null)j.addProperty("vehicle",c.player.getVehicle().getUUID().toString());
j.addProperty("readiness",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState.readinessStatus());
reply.complete(j.toString());
''')


def observe():
    return client('''
c.options.pauseOnLostFocus=false;c.setScreen(null);
for(String key:new String[]{"immersiveastra.independent.framesListener","immersiveastra.independent.screenListener"}){
    Object previous=System.getProperties().remove(key);
    if(previous!=null)net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(previous);
}
final com.google.gson.JsonObject[] frames=new com.google.gson.JsonObject[4096];
final java.util.concurrent.atomic.AtomicInteger index=new java.util.concurrent.atomic.AtomicInteger();
final java.util.concurrent.atomic.AtomicInteger loading=new java.util.concurrent.atomic.AtomicInteger();
java.util.function.Consumer<net.minecraftforge.client.event.ScreenEvent.Opening> screen=event->{
    if(event.getNewScreen() instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen||event.getNewScreen() instanceof net.minecraft.client.gui.screens.ProgressScreen)loading.incrementAndGet();
};
java.util.function.Consumer<net.minecraftforge.event.TickEvent.RenderTickEvent> tick=event->{
    if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END||c.player==null||c.level==null)return;
    int n=index.getAndIncrement();com.google.gson.JsonObject frame=new com.google.gson.JsonObject();
    frame.addProperty("tick",n);frame.addProperty("dimension",c.level.dimension().location().toString());
    frame.addProperty("h",cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState.altitude(1));
    frame.addProperty("cameraH",cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.altitude());
    frame.addProperty("nanos",System.nanoTime());
    frame.addProperty("fps",c.getFps());frame.addProperty("mounted",c.player.getVehicle()!=null);
    frame.addProperty("screen",c.screen==null?"none":c.screen.getClass().getName());frames[n%4096]=frame;
};
net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL,false,net.minecraftforge.client.event.ScreenEvent.Opening.class,screen);
net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL,false,net.minecraftforge.event.TickEvent.RenderTickEvent.class,tick);
System.getProperties().put("immersiveastra.independent.framesListener",tick);System.getProperties().put("immersiveastra.independent.screenListener",screen);
System.getProperties().put("immersiveastra.independent.frames",frames);System.getProperties().put("immersiveastra.independent.loading",loading);
reply.complete("observing bounded 4096 rendered frames");
''')


def observations():
    return client('''
com.google.gson.JsonObject j=new com.google.gson.JsonObject();com.google.gson.JsonArray a=new com.google.gson.JsonArray();
Object stored=System.getProperties().get("immersiveastra.independent.frames");
if(stored!=null){
    java.util.List<com.google.gson.JsonObject> ordered=new java.util.ArrayList<>();
    for(com.google.gson.JsonObject frame:(com.google.gson.JsonObject[])stored)if(frame!=null)ordered.add(frame);
    com.google.gson.JsonObject[] frames=ordered.toArray(new com.google.gson.JsonObject[0]);
    java.util.Arrays.sort(frames,java.util.Comparator.comparingInt(frame->frame.get("tick").getAsInt()));
    java.util.BitSet keep=new java.util.BitSet();double maximum=0;
    for(int n=0;n<frames.length;n++){
        if(n<4||n>=frames.length-4)keep.set(n);
        if(n>0){
            maximum=Math.max(maximum,(frames[n].get("nanos").getAsLong()-frames[n-1].get("nanos").getAsLong())/1e6);
            if(!frames[n].get("dimension").getAsString().equals(frames[n-1].get("dimension").getAsString()))keep.set(Math.max(0,n-4),Math.min(frames.length,n+5));
        }
    }
    for(int n=keep.nextSetBit(0);n>=0;n=keep.nextSetBit(n+1))a.add(frames[n]);
    j.addProperty("frameCount",frames.length);j.addProperty("maxFrameMs",maximum);
}
j.add("frames",a);Object loading=System.getProperties().get("immersiveastra.independent.loading");
j.addProperty("loadingScreens",loading==null?-1:((java.util.concurrent.atomic.AtomicInteger)loading).get());reply.complete(j.toString());
''')


def stop_observing():
    return client('''
for(String key:new String[]{"immersiveastra.independent.framesListener","immersiveastra.independent.screenListener"}){
    Object listener=System.getProperties().remove(key);
    if(listener!=null)net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(listener);
}
System.getProperties().remove("immersiveastra.independent.frames");System.getProperties().remove("immersiveastra.independent.loading");
reply.complete("observation stopped");
''')


def forget_terrain_patch():
    return client('''
Class iris=Class.forName("net.irisshaders.iris.Iris");
Object manager=iris.getMethod("getPipelineManager").invoke(null);
Object pipeline=manager.getClass().getMethod("getPipelineNullable").invoke(manager);
Object terrain=pipeline.getClass().getMethod("getSodiumTerrainPipeline").invoke(pipeline);
var field=terrain.getClass().getDeclaredField("rocket$patchedSources");field.setAccessible(true);((java.util.Map)field.get(terrain)).clear();
reply.complete("next terrain source patch will run normally");
''')


def wait_for(target, seconds=35):
    samples = []
    began = time.monotonic()
    # Keep bridge compilation out of the expected crossing frame for the local fixture.
    time.sleep(8)
    while time.monotonic() - began < seconds:
        state = probe()
        samples.append(state)
        if state["dimension"] == target and state["leases"] == 0:
            return {"samples": samples, "elapsed": time.monotonic() - began, "client": snapshot()}
        time.sleep(.3)
    raise RuntimeError(f"Transfer timed out: {samples[-1]}")


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action",choices=["state","observe","observations","rocket-fixture","return-fixture","unboard-fixture","restore-pad","safety","rocket","uncached-rocket","bundle-rocket","payload","elytra","cancel"])
    args=parser.parse_args()
    if args.action=="elytra":
        import flight_runtime_suite as runtime
        execute=runtime.execute
        runtime.execute=lambda code: execute(srg(code))
        sys.argv=["flight_runtime_suite.py","--rounds","1","--output",str(ROOT/".local-cache/validation/independent-elytra.json")]
        runtime.main();return
    if args.action=="cancel":
        report={"fixturePhases":True}
        try:
            client("cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState.setDebugReadyDelayTicks(1200);reply.complete(Boolean.TRUE.toString());")
            probe("rocket-fixture");time.sleep(2)
            report["prepared"]=snapshot()
            assert report["prepared"]["preparedScene"]=="destination chunks=25/25", "Destination never prepared"
            probe("unboard-fixture");time.sleep(.5)
            report["cancelled"]=snapshot();report["server"]=probe()
            assert report["cancelled"]["preparedScene"]=="awaiting destination description"
            assert report["server"]["leases"]==0 and not report["server"]["noGravity"]
            report["result"]="PASS"
        finally:
            client("cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState.setDebugReadyDelayTicks(0);reply.complete(Boolean.TRUE.toString());")
            probe("restore-pad")
            (ROOT/".local-cache/validation/independent-preparation-cancel.json").write_text(json.dumps(report,indent=2)+"\n")
        print(json.dumps(report,indent=2));return
    if args.action=="payload":
        response=request("exec",{"code":srg((ROOT/"tools/probes/flight_payload_lifetime.java").read_text())})
        if not response.get("ok"): raise RuntimeError(json.dumps(response))
        result=response["result"]["result"].rsplit("  [",1)[0]
        report=json.loads(result)
        (ROOT/".local-cache/validation/independent-payload-lifetime.json").write_text(json.dumps(report,indent=2)+"\n")
        print(json.dumps(report,indent=2));return
    if args.action=="state":
        print(json.dumps({"server":probe(),"client":snapshot()},indent=2));return
    if args.action=="observe": print(observe());return
    if args.action=="observations": print(json.dumps(observations(),indent=2));return
    if args.action=="safety":
        report={"fixturePhases":True,"initial":probe()}
        try:
            probe("safety-setup");time.sleep(3);observe();probe("safety-drop")
            report["arrival"]=wait_for("minecraft:overworld")
            arrival=report["arrival"]["samples"][-1]
            assert arrival["alive"] and arrival["health"]==report["initial"]["health"]
            assert not arrival["debugFlag"] and not arrival["rocketFlag"] and not arrival["noGravity"]
            report["observations"]=observations()
            assert report["observations"]["loadingScreens"]==0
            report["result"]="PASS"
        finally:
            probe("restore-flags")
            stop_observing()
            output=ROOT/".local-cache/validation/independent-safety.json"
            output.parent.mkdir(parents=True,exist_ok=True)
            output.write_text(json.dumps(report,indent=2)+"\n")
            print(json.dumps({"result":report.get("result","FAIL"),"report":str(output),"arrival":report.get("arrival",{}).get("samples",[None])[-1]},indent=2))
        return
    if args.action not in ("rocket","uncached-rocket","bundle-rocket"): print(probe(args.action));return
    uncached=args.action=="uncached-rocket"
    bundled=args.action=="bundle-rocket"
    report={"fixturePhases":True,"terrainPatchCacheDisabled":uncached,"bundledRespawnFixture":bundled,"initial":probe(),"initialClient":snapshot()}
    try:
        if bundled: probe("bundle-on")
        observe()
        if uncached: forget_terrain_patch()
        probe("rocket-fixture");camera("orbit")
        report["ascent"]=wait_for("immersiveastra:space")
        report["ascentScreenshot"]=str(capture("independent-rocket-space"))
        origin=report["ascent"]["samples"][-1]
        if uncached: forget_terrain_patch()
        probe("return-fixture")
        report["return"]=wait_for("minecraft:overworld")
        returned=report["return"]["samples"][-1]
        assert (origin["player"],origin["vehicle"],origin["flight"])==(returned["player"],returned["vehicle"],returned["flight"])
        assert report["return"]["client"]["vehicle"]==returned["vehicle"]
        assert report["return"]["client"]["completed"]==report["initialClient"]["completed"]+2
        assert report["return"]["client"]["preparedAdoptions"]==report["initialClient"]["preparedAdoptions"]+2, "Prepared destination was not adopted"
        assert report["return"]["client"]["frameHandoffs"]==report["initialClient"]["frameHandoffs"]+2, "World handoff did not run at the render boundary"
        assert report["return"]["client"]["fallbackFlushes"]==report["initialClient"]["fallbackFlushes"], "Packet barrier fell back outside the render boundary"
        pipeline=report["initialClient"].get("pipeline",0)
        if pipeline and report["initialClient"].get("sharedPipelineDimension"):
            assert all(report[leg]["client"]["pipeline"]==pipeline for leg in ("ascent","return")), "Shader pipeline rebuilt during flight"
            if not uncached:
                assert report["return"]["client"]["terrainPatchReuses"]>=report["initialClient"]["terrainPatchReuses"]+2, "Terrain shader sources were repatched during flight"
            assert report["return"]["client"]["cameraHistoryRebases"]>=report["initialClient"]["cameraHistoryRebases"]+2, "Oculus camera history was not rebased"
        report["observations"]=observations()
        assert report["observations"]["loadingScreens"]==0, "ReceivingLevelScreen opened"
        frames=sorted(report["observations"]["frames"],key=lambda frame:frame["tick"])
        report["crossings"]=[{"from":a["dimension"],"to":b["dimension"],
                              "frameMs":(b["nanos"]-a["nanos"])/1e6,
                              "altitudeDelta":b["h"]-a["h"],"cameraDelta":b["cameraH"]-a["cameraH"],
                              "mounted":b["mounted"]}
                             for a,b in zip(frames,frames[1:]) if a["dimension"]!=b["dimension"]]
        assert len(report["crossings"])==2, "Missing rendered crossing"
        assert all(crossing["mounted"] and abs(crossing["cameraDelta"]-crossing["altitudeDelta"])<16
                   for crossing in report["crossings"]), "First-frame camera interpolation discontinuity"
        if bundled:
            report["bundleCleanup"]=probe("bundle-off")
            assert report["bundleCleanup"]["bundledRespawns"]==2, "Respawns were not actually bundled"
        report["result"]="PASS"
    finally:
        stop_observing()
        if bundled and "bundleCleanup" not in report: report["bundleCleanup"]=probe("bundle-off")
        output=ROOT/".local-cache/validation"/("independent-rocket-bundled.json" if bundled else "independent-rocket-uncached.json" if uncached else "independent-rocket.json")
        output.parent.mkdir(parents=True,exist_ok=True)
        output.write_text(json.dumps(report,indent=2)+"\n")
        print(json.dumps({"result":report.get("result","FAIL"),"report":str(output),
                          "ascentClient":report.get("ascent",{}).get("client"),
                          "returnClient":report.get("return",{}).get("client")},indent=2))


if __name__=="__main__": main()
