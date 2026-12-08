"""GCYR profile lifecycle checks; the caller controls client restart and world config edits."""
import argparse
import json
import time

from launch_complex_suite import ROOT, client, operate
from launch_debris_trace import server
from provider_contract_probe import java

REPORT = ROOT / ".local-cache/provider-lifecycle-validation.json"


def snapshot():
    authoritative = server(java('''
var snap=@SERVICE@.serverSnapshot();var out=new com.google.gson.JsonObject();
out.addProperty("epoch",snap.epoch().toString());out.addProperty("revision",snap.revision());
out.addProperty("hash",snap.catalog().hash());out.addProperty("profile",snap.profile().toString());
out.addProperty("ready",@SERVICE@.ready(p));out.addProperty("diagnostic",snap.diagnostic());
out.addProperty("pinned",cn.minerealms.ImmersiveAstra.platform.forge.IntegrationSavedData.get/**/(s).backend());
out.addProperty("replaces",@SERVICE@.replacesRockets());out.addProperty("cabin",@SERVICE@.adaptsCabin());
reply.complete(out.toString());
'''))
    received = client(java('''
var snap=@SERVICE@.clientSnapshot();var out=new com.google.gson.JsonObject();
out.addProperty("epoch",snap.epoch().toString());out.addProperty("revision",snap.revision());
out.addProperty("hash",snap.catalog().hash());out.addProperty("profile",snap.profile().toString());
out.addProperty("visuals",@SERVICE@.clientEarthVisuals());
out.addProperty("nativeSky",argent_matter.gcyr.client.dimension.ClientModSkies.DIMENSION_SPECIAL_EFFECTS.containsKey(new net.minecraft.resources.ResourceLocation("gcyr","overworld_orbit")));
reply.complete(out.toString());
'''))
    for key in ("epoch", "revision", "hash", "profile"):
        assert authoritative[key] == received[key], (key, authoritative, received)
    assert authoritative["ready"] and authoritative["pinned"] == "gcyr", authoritative
    assert received["nativeSky"] != received["visuals"], received
    return {"server": authoritative, "client": received}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("status", "reload", "invalid-ack", "inactive", "restart"))
    args = parser.parse_args()
    report = json.loads(REPORT.read_text("utf-8")) if REPORT.exists() else {}
    before = snapshot()
    if args.action == "reload":
        server('s.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4),"reload");reply.complete("reload queued");')
        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            time.sleep(1)
            try:
                after = snapshot()
            except AssertionError:
                continue
            if after["server"]["revision"] > before["server"]["revision"]:
                break
        else:
            raise TimeoutError("Reload did not publish a confirmed snapshot")
        assert after["server"]["epoch"] == before["server"]["epoch"]
        assert after["server"]["hash"] == before["server"]["hash"]
        result = {"before": before, "after": after}
    elif args.action == "invalid-ack":
        result = server(java('''
var snap=@SERVICE@.serverSnapshot();
@SERVICE@.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(p));
@SERVICE@.acknowledge(p,snap.epoch(),Long.MAX_VALUE,snap.catalog().hash());
@SERVICE@.acknowledge(p,java.util.UUID.randomUUID(),snap.revision(),snap.catalog().hash());
@SERVICE@.acknowledge(p,snap.epoch(),snap.revision(),"0".repeat(64));
if(@SERVICE@.ready(p))throw new IllegalStateException("Invalid acknowledgement accepted");
@SERVICE@.sync(p);reply.complete("invalid epoch/revision/hash rejected");
'''))
        time.sleep(1)
        result = {"rejected": result, "recovered": snapshot()}
    elif args.action == "inactive":
        assert not before["server"]["replaces"] and not before["server"]["cabin"] and not before["client"]["visuals"], before
        result = before
    elif args.action == "restart":
        previous = report["status"]
        assert before["server"]["epoch"] != previous["server"]["epoch"]
        assert before["server"]["hash"] == previous["server"]["hash"]
        assert before["server"]["profile"] == previous["server"]["profile"]
        mission = json.loads((ROOT / ".local-cache/provider-mission-validation.json").read_text("utf-8"))
        assert mission["result"] == "PASS", mission.get("result")
        landed = mission["events"][-1]
        restored = operate(action="status")
        for key in ("phase", "dimension", "rocketId", "flightId", "health"):
            assert restored[key] == landed[key], (key, landed[key], restored[key])
        assert restored["phase"] == "LANDED" and restored["formed"] and restored["commissioned"], restored
        result = {"before": previous, "after": before,
                  "savedMission": {key: restored[key] for key in
                                   ("phase", "dimension", "rocketId", "flightId", "health", "formed", "commissioned")}}
    else:
        result = before
    report[args.action] = result
    REPORT.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"result": "PASS", "check": args.action, "state": result}, indent=2), flush=True)


if __name__ == "__main__":
    main()
