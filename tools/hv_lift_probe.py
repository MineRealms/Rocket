"""Observe the real HV elevator and exercise ordinary client interactions.

Does not teleport players, set elevator targets, or assign rocket phases.
"""
import argparse
import json
import os
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
os.environ.setdefault("ROCKET_BRIDGE_PORT", "48792")
os.environ.setdefault("ROCKET_BRIDGE_TOKEN_FILE", str(
    ROOT / ".local-cache/gcyr-client/RosettaRemoteDebugBridge/remote-token.txt"))

from shaderpack_capture_suite import client
from srg_probe import members


def status():
    return client('''
var j=new com.google.gson.JsonObject();
j.addProperty("position",c.player.position().toString());
j.addProperty("ground",c.player.onGround());j.addProperty("flying",c.player.getAbilities().flying);
j.addProperty("vehicle",String.valueOf(c.player.getVehicle()));
j.addProperty("screen",String.valueOf(c.screen));j.addProperty("hit",String.valueOf(c.hitResult));
if(c.hitResult instanceof net.minecraft.world.phys.EntityHitResult){
 var target=((net.minecraft.world.phys.EntityHitResult)c.hitResult).m_82443_();
 j.addProperty("hitEntity",target.getClass().getSimpleName());
 if(target instanceof cn.minerealms.ImmersiveAstra.hv.HvControlEntity)j.addProperty("hitRole",((cn.minerealms.ImmersiveAstra.hv.HvControlEntity)target).role());
}
var pads=new com.google.gson.JsonArray();var controls=new com.google.gson.JsonArray();
for(var e:c.level.entitiesForRendering()){
 if(e instanceof cn.minerealms.ImmersiveAstra.hv.HvPadEntity){
  var p=(cn.minerealms.ImmersiveAstra.hv.HvPadEntity)e;var q=new com.google.gson.JsonObject();
  q.addProperty("id",p.getUUID().toString());q.addProperty("position",p.position().toString());
  q.addProperty("state",p.state().toString());q.addProperty("localPlayer",p.localPosition(c.player.position()).toString());
  q.addProperty("ready",cn.minerealms.ImmersiveAstra.hv.HvMeshData.padReady(p,p.vehicle()));pads.add(q);
 }
 if(e instanceof cn.minerealms.ImmersiveAstra.hv.HvControlEntity){
  var p=(cn.minerealms.ImmersiveAstra.hv.HvControlEntity)e;var q=new com.google.gson.JsonObject();
  q.addProperty("role",p.role());q.addProperty("parent",p.parentUuid().toString());
  q.addProperty("position",p.position().toString());controls.add(q);
 }
}
j.add("pads",pads);j.add("controls",controls);reply.complete(j.toString());
''')


def aim(role):
    return client('''
var e=c.level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.hv.HvControlEntity.class,c.player.getBoundingBox().inflate(6))
 .stream().filter(p->p.role()==@ROLE@).min(java.util.Comparator.comparingDouble(p->p.m_20280_(c.player))).orElseThrow();
c.setScreen(null);
double dx=e.getX()-c.player.getX(),dy=e.getY()+.35-c.player.getEyeY(),dz=e.getZ()-c.player.getZ();
c.player.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));
c.player.setXRot((float)-Math.toDegrees(Math.atan2(dy,Math.sqrt(dx*dx+dz*dz))));
reply.complete("aimed ordinary crosshair at control "+@ROLE@);
'''.replace("@ROLE@", str(role)))


def use():
    key = "c.options." + members()[1][("net/minecraft/client/Options", "keyUse")]
    return client('var f=net.minecraft.client.KeyMapping.class.getDeclaredField("f_90816_");'
                  'f.setAccessible(true);net.minecraft.client.KeyMapping.m_90835_('
                  '((com.mojang.blaze3d.platform.InputConstants.Key)f.get(' + key + ')));'
                  'reply.complete("ordinary use clicked");')


def trace(label, seconds, click):
    client('''
var pad=c.level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.hv.HvPadEntity.class,c.player.getBoundingBox().inflate(100))
 .stream().filter(p->p.vehicle()==cn.minerealms.ImmersiveAstra.hv.HvVehicle.C20)
 .min(java.util.Comparator.comparingDouble(p->p.m_20280_(c.player))).orElseThrow();
var rows=new com.google.gson.JsonArray();long began=System.nanoTime();
var watcher=new java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<net.minecraftforge.event.TickEvent.RenderTickEvent>>();
watcher.set(e->{
 if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
 double elapsed=(System.nanoTime()-began)/1e9;
 if(elapsed>@SECONDS@){net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(watcher.get());System.setProperty("immersiveastra.hv.lift.trace",rows.toString());return;}
 var row=new com.google.gson.JsonArray();row.add(elapsed);row.add(c.player.getY());
 row.add(c.gameRenderer.getMainCamera().m_90583_().f_82480_);
 row.add(pad.getY()+5.2+pad.liftRender(e.renderTickTime));row.add(c.player.onGround());
 rows.add(row);
});
System.clearProperty("immersiveastra.hv.lift.trace");
net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL,false,net.minecraftforge.event.TickEvent.RenderTickEvent.class,watcher.get());reply.complete("recording");
'''.replace("@SECONDS@", str(seconds)))
    if click:
        use()
    deadline = time.monotonic() + seconds + 15
    while time.monotonic() < deadline:
        rows = client('reply.complete(System.getProperty("immersiveastra.hv.lift.trace","pending"));')
        if rows != "pending":
            break
        time.sleep(1)
    else:
        raise RuntimeError("Frame trace did not finish")
    if isinstance(rows, str):
        rows = json.loads(rows)
    moving = [r for a, r in zip(rows, rows[1:]) if abs(r[3] - a[3]) > .001]
    residuals = [r[2] - r[3] for r in moving]
    reverse = [{"time": b[0], "cameraDelta": b[2] - a[2], "floorDelta": b[3] - a[3]}
               for a, b in zip(rows, rows[1:]) if abs(b[3] - a[3]) > .001
               and (b[2] - a[2]) * (b[3] - a[3]) < -.0001 and abs(b[2] - a[2]) > .05]
    report = {"frames": len(rows), "movingFrames": len(moving),
              "cameraFloorRange": max(residuals) - min(residuals) if residuals else None,
              "reverseJumps": reverse, "rows": rows, "state": status()}
    if moving:
        low, high = min(r[3] for r in moving) + 2, max(r[3] for r in moving) - 2
        steady = [r[2] - r[3] for r in moving if low <= r[3] <= high]
        report["steadyCameraFloorRange"] = max(steady) - min(steady) if steady else None
    output = ROOT / (".local-cache/validation/hv-lift-" + label + ".json")
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k: v for k, v in report.items() if k not in ("rows", "state")}, indent=2))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("status", "aim", "use", "trace"))
    parser.add_argument("--role", type=int, choices=range(4), default=2)
    parser.add_argument("--label", default="current")
    parser.add_argument("--seconds", type=float, default=20)
    parser.add_argument("--use", action="store_true")
    args = parser.parse_args()
    if args.operation == "status":
        print(json.dumps(status(), indent=2))
    elif args.operation == "aim":
        print(aim(args.role))
    elif args.operation == "use":
        print(use())
    else:
        if not 1 <= args.seconds <= 40:
            parser.error("trace seconds must be within [1, 40]")
        trace(args.label, args.seconds, args.use)


if __name__ == "__main__":
    main()
