"""Read-only telemetry and GPU captures for the opt-in real-player lunar fixture."""
import argparse
import json
import os
from pathlib import Path
import time

ROOT = Path(__file__).resolve().parents[1]
GAME = ROOT / ".local-cache/gcyr-client"
os.environ.setdefault("ROCKET_BRIDGE_PORT", "48792")
os.environ.setdefault("ROCKET_BRIDGE_TOKEN_FILE", str(GAME / "RosettaRemoteDebugBridge/remote-token.txt"))

from flight_runtime_suite import execute
from srg_probe import srg
from shaderpack_capture_suite import client, capture


def status():
    # Preserve GT's inventory method name when vanilla mappings use the same name.
    return execute(srg("""
net.minecraft.server.MinecraftServer s = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
com.google.gson.JsonObject j = new com.google.gson.JsonObject();
j.addProperty("tick", s.getTickCount());
com.google.gson.JsonArray players = new com.google.gson.JsonArray();
for (var p : s.getPlayerList().getPlayers()) {
    var q = new com.google.gson.JsonObject();
    q.addProperty("name", p.getGameProfile().getName());
    q.addProperty("dimension", p.level().dimension().location().toString());
    q.addProperty("position", p.position().toString());
    q.addProperty("vehicle", p.getVehicle() == null ? "none" : p.getVehicle().getUUID().toString());
    int samples=0;for(int slot=0;slot<36;slot++){
        var stack=p.getInventory().m_8020_(slot);
        if(stack.m_41720_()==cn.minerealms.ImmersiveAstra.lunar.LunarContent.LUNAR_SAMPLE.get())samples+=stack.m_41613_();
    }
    q.addProperty("lunarSamples",samples);
    players.add(q);
}
j.add("players", players);
com.google.gson.JsonArray ships = new com.google.gson.JsonArray();
for (var level : s.getAllLevels()) for (var e : level.getAllEntities()) {
    if (!(e instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity)
        && !(e instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity)) continue;
    var q = new com.google.gson.JsonObject();
    q.addProperty("id", e.getUUID().toString());
    q.addProperty("dimension", level.dimension().location().toString());
    q.addProperty("position", e.position().toString());
    q.addProperty("passengers", e.getPassengers().size());
    if(e instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity) {
        var r = (cn.minerealms.ImmersiveAstra.hv.HvRocketEntity)e;
        q.addProperty("kind", r.vehicle().name());
        q.addProperty("debris", r.isDebris());
        q.addProperty("docked", r.docked());
        q.addProperty("state", r.state().toString());
        q.addProperty("transfers", r.transfers());
    } else if(e instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity) {
        var r = (cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity)e;
        q.addProperty("kind", "lunar_lander");
        q.addProperty("phase", r.phase().name());
        q.addProperty("sampled", r.sampled());
        q.addProperty("state", r.state().toString());
        q.addProperty("transfers", r.transfers());
    }
    ships.add(q);
}
j.add("ships", ships);
com.google.gson.JsonArray missions = new com.google.gson.JsonArray();
for(var m : cn.minerealms.ImmersiveAstra.hv.HvProgramData.get(s).missions()) {
    var q = new com.google.gson.JsonObject();
    q.addProperty("id", m.id.toString());
    q.addProperty("entity", m.entity.toString());
    q.addProperty("dimension", m.dimension.location().toString());
    q.addProperty("position", m.x + "," + m.y + "," + m.z);
    q.addProperty("phase", m.phase);
    q.addProperty("active", m.active);
    q.addProperty("landed", m.landed);
    q.addProperty("flightVerified", m.flight);
    q.addProperty("orbitVerified", m.orbit);
    q.addProperty("collected", m.collected);
    q.addProperty("usedPropellant", m.used);
    q.addProperty("jettisonedPropellant", m.jettisoned);
    q.addProperty("energyUsed", m.energy);
    q.addProperty("elapsed", m.elapsed);
    q.addProperty("failure", m.failure);
    q.addProperty("transfers", m.transfers);
    var home=s.getLevel(m.homeDimension);
    var ground=home==null?null:com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(home,m.site);
    if(ground instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine){
        var pad=(cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine)ground;
        q.addProperty("groundStatus",pad.status());
        var output=pad.output();
        var items=new com.google.gson.JsonArray();
        if(output!=null)for(int slot=0;slot<output.astraGtInventory().getSlots();slot++){
            var stack=output.astraGtInventory().getStackInSlot(slot);
            if(!stack.m_41619_())items.add(stack.toString()+" "+stack.m_41783_());
        }
        q.add("groundOutput",items);
    }
    missions.add(q);
}
j.add("missions", missions);
com.google.gson.JsonArray stations = new com.google.gson.JsonArray();
for(var station : cn.minerealms.ImmersiveAstra.station.StationData.get(s).all()) {
    var q = new com.google.gson.JsonObject();
    q.addProperty("id", station.id.toString());
    q.addProperty("status", station.status.name());
    q.addProperty("body", station.body);
    q.addProperty("travel", station.travel.name());
    q.addProperty("anchor", station.anchor().toString());
    q.addProperty("docked", station.docked.toString());
    q.addProperty("fuel", station.fuel);
    q.addProperty("oxidizer", station.oxidizer);
    q.addProperty("energy", station.energy);
    q.addProperty("oxygen", station.oxygen);
    q.addProperty("scrubber", station.absorber);
    q.addProperty("commissioned", station.commissioned);
    q.addProperty("constructionCursor", station.cursor);
    q.addProperty("fullCargo", cn.minerealms.ImmersiveAstra.station.StationService.hasConstructionCargo(station));
    q.addProperty("failure", station.failure);
    stations.add(q);
}
j.add("stations", stations);
return j.toString();
""").replace("astraGtInventory", "getInventory"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--capture", metavar="LABEL")
    args = parser.parse_args()
    report = {"time": time.strftime("%Y-%m-%dT%H:%M:%S"), "server": status(), "frames": []}
    report["scene"] = client('''
var scene=cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.class;
var j=new com.google.gson.JsonObject();
j.addProperty("active",cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.active());
j.addProperty("surface",cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.surface());
j.addProperty("body",cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.body());
j.addProperty("sun",cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.sun().toString());
j.addProperty("earth",cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.earth().toString());
j.addProperty("moon",cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.moon().toString());
j.addProperty("sunRadius",cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.sunRadius());
reply.complete(j.toString());
''')
    if args.capture:
        capture("real-lunar-" + args.capture, report, GAME)
    out = ROOT / ".local-cache/validation" / ("lunar-client-" + (args.capture or "status") + ".json")
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
