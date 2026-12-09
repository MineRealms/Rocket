"""Drive ordinary client key bindings through the in-game debug bridge.

This never assigns mission phases, cabin positions, or server passenger state.
"""
import argparse
import json
import os
import time
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
os.environ.setdefault("ROCKET_BRIDGE_PORT", "48792")
os.environ.setdefault("ROCKET_BRIDGE_TOKEN_FILE", str(
    ROOT / ".local-cache/gcyr-client/RosettaRemoteDebugBridge/remote-token.txt"))

from shaderpack_capture_suite import client
from flight_runtime_suite import execute
from srg_probe import members, srg


def binding(name):
    if name == "exit":
        return "cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.EXIT"
    field = {"forward": "keyUp", "back": "keyDown", "left": "keyLeft",
             "right": "keyRight", "shift": "keyShift", "jump": "keyJump"}[name]
    return "c.options." + members()[1][("net/minecraft/client/Options", field)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("panel")
    look = sub.add_parser("look")
    look.add_argument("yaw", type=float)
    look.add_argument("pitch", type=float)
    hold = sub.add_parser("hold")
    hold.add_argument("key", choices=("exit", "forward", "back", "left", "right", "shift", "jump"))
    hold.add_argument("seconds", type=float)
    args = parser.parse_args()
    if args.command == "panel":
        print(client('net.minecraft.client.KeyMapping.m_90835_('
                     'com.mojang.blaze3d.platform.InputConstants.m_84827_(82,0));'
                     'reply.complete("ordinary R binding clicked");'))
    elif args.command == "look":
        if not -360 <= args.yaw <= 360 or not -90 <= args.pitch <= 90:
            parser.error("look angles out of range")
        print(client(f'c.player.setYRot({args.yaw}f);c.player.setXRot({args.pitch}f);'
                     'reply.complete("client view changed");'))
    else:
        if not 0 < args.seconds <= 5:
            parser.error("hold duration must be within (0, 5] seconds")
        key = binding(args.key)
        ticks = max(1, round(args.seconds * 20))
        result_key = "immersiveastra.test.keyPulse." + uuid.uuid4().hex
        code = '''
var remaining=new java.util.concurrent.atomic.AtomicInteger(@TICKS@);
var peakExit=new java.util.concurrent.atomic.AtomicInteger();
var peakServerExit=new java.util.concurrent.atomic.AtomicInteger();
var heldTicks=new java.util.concurrent.atomic.AtomicInteger();
var freshServerTicks=new java.util.concurrent.atomic.AtomicInteger();
var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
var pilot=server.getPlayerList().getPlayers().get(0);
var serverShip=pilot.getVehicle();
boolean crewShip=serverShip instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity||serverShip instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
java.lang.reflect.Field exitField=crewShip?serverShip.getClass().getDeclaredField("exitTicks"):null;
if(exitField!=null)exitField.setAccessible(true);
java.lang.reflect.Field lastExitField=exitField==null?null:serverShip.getClass().getDeclaredField("lastExit");
if(lastExitField!=null)lastExitField.setAccessible(true);
int initialAge=serverShip==null?-1:serverShip.f_19797_;
var holder=new java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<net.minecraftforge.event.TickEvent.ClientTickEvent>>();
java.util.function.Consumer<net.minecraftforge.event.TickEvent.ClientTickEvent> pulse=event->{
    if(event.phase==net.minecraftforge.event.TickEvent.Phase.START){if(c.screen==null)@KEY@.setDown(true);return;}
    if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
    var ship=c.player==null?null:c.player.getVehicle();
    if(@KEY@.isDown())heldTicks.incrementAndGet();
    if(ship instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity)peakExit.set(Math.max(peakExit.get(),((cn.minerealms.ImmersiveAstra.hv.HvRocketEntity)ship).state().getInt("ExitTicks")));
    if(ship instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity)peakExit.set(Math.max(peakExit.get(),((cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity)ship).state().getInt("ExitTicks")));
    try{if(exitField!=null){peakServerExit.set(Math.max(peakServerExit.get(),((Number)exitField.get(serverShip)).intValue()));if(serverShip.f_19797_-((Number)lastExitField.get(serverShip)).intValue()<=3)freshServerTicks.incrementAndGet();}}catch(Exception error){reply.completeExceptionally(error);}
    if(remaining.decrementAndGet()<=0){
        boolean down=@KEY@.isDown();
        @KEY@.setDown(false);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(holder.get());
        reply.complete("client key pulse completed; keyDown="+down+" heldTicks="+heldTicks.get()+" freshServerTicks="+freshServerTicks.get()+" serverAgeDelta="+(serverShip==null?0:serverShip.f_19797_-initialAge)+" peakExitTicks="+peakExit.get()+" peakServerExitTicks="+peakServerExit.get()+" vehicle="+ship);
    }
};
holder.set(pulse);
net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,false,net.minecraftforge.event.TickEvent.ClientTickEvent.class,pulse);
@KEY@.setDown(true);
'''.replace("@TICKS@", str(ticks)).replace("@KEY@", key)
        # Rosetta exec runs on the server thread. Return before waiting for client
        # ticks so the integrated server can keep processing vehicle controls.
        queued = '''
net.minecraft.client.Minecraft c=net.minecraft.client.Minecraft.getInstance();
java.util.concurrent.CompletableFuture<String> reply=new java.util.concurrent.CompletableFuture<>();
reply.whenComplete((value,error)->System.setProperty("@RESULT@",error==null?value:"ERROR: "+error));
c.execute(()->{try{@CODE@}catch(Throwable error){reply.completeExceptionally(error);}});
return "key pulse queued";
'''.replace("@RESULT@", result_key).replace("@CODE@", code)
        try:
            execute(srg(queued))
            began = time.monotonic()
            time.sleep(args.seconds + 0.5)
            while time.monotonic() - began < 30:
                result = execute('return System.getProperty("' + result_key + '","pending");')
                if result != "pending":
                    if result.startswith("ERROR:"):
                        raise RuntimeError(result)
                    break
                time.sleep(0.5)
            else:
                raise TimeoutError("Client key pulse did not complete")
        finally:
            client(key + '.setDown(false);reply.complete("key released");')
            execute('System.clearProperty("' + result_key + '");return "pulse cleaned";')
        print(json.dumps({"key": args.key, "heldClientTicks": ticks, "released": True,
                          "client": result}))


if __name__ == "__main__":
    main()
