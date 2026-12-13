"""Check saved exhibition GT structures in the running production client."""
import argparse
import json
from pathlib import Path
import sys
import time

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "tools"))
from flight_probe import request
from srg_probe import srg


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--game-dir", type=Path, required=True)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    game = args.game_dir.resolve()
    token = game / "RosettaRemoteDebugBridge/remote-token.txt"
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    rows = manifest["machines"]

    def run(code):
        response = request("exec", {"code": srg(code)}, 48792, token)
        if not response.get("ok"):
            raise RuntimeError(json.dumps(response, ensure_ascii=False))
        return response["result"]["result"].rsplit("  [", 1)[0]

    payload = json.dumps(json.dumps(rows, separators=(",", ":")))
    common = """
var s=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();var l=s.overworld();
var rows=com.google.gson.JsonParser.parseString(@ROWS@).getAsJsonArray();
""".replace("@ROWS@", payload)
    run(common + """
for(var row:rows){var a=row.getAsJsonObject().get("position").getAsString().split(", ");int x=Integer.parseInt(a[0]),z=Integer.parseInt(a[2]);l.getChunkAt(new net.minecraft.core.BlockPos(x,80,z));l.setChunkForced(x>>4,z>>4,true);}
return "Exhibit controller chunks loaded";
""")
    time.sleep(10)
    result = run(common + """
var output=new com.google.gson.JsonObject();var checks=new com.google.gson.JsonArray();int formed=0;
var type=Class.forName("com.gregtechceu.gtceu.api.machine.MetaMachine");
for(var row:rows){
 var record=row.getAsJsonObject();var a=record.get("position").getAsString().split(", ");
 var pos=new net.minecraft.core.BlockPos(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]));Object machine=null;
 for(var method:type.getMethods())if(method.getName().equals("getMachine")&&method.getParameterCount()==2&&method.getParameterTypes()[0].isInstance(l)&&method.getParameterTypes()[1].isInstance(pos))machine=method.invoke(null,l,pos);
 boolean ok=machine!=null&&(Boolean)machine.getClass().getMethod("isFormed").invoke(machine);
 var check=new com.google.gson.JsonObject();check.addProperty("id",record.get("id").getAsString());check.addProperty("position",record.get("position").getAsString());check.addProperty("formed",ok);checks.add(check);if(ok)formed++;
}
output.addProperty("expected",rows.size());output.addProperty("formed",formed);output.add("machines",checks);
var stations=new com.google.gson.JsonArray();for(var station:cn.minerealms.ImmersiveAstra.station.StationData.get(s).all())if(station.owns(s.getPlayerList().getPlayers().get(0).getUUID())){var data=new com.google.gson.JsonObject();data.addProperty("name",station.name);data.addProperty("status",station.status.name());data.addProperty("anchor",station.anchor().m_123344_());stations.add(data);}output.add("stations",stations);
return output;
""")
    parsed = json.loads(result)
    args.output.write_text(json.dumps(parsed, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps({"expected": parsed["expected"], "formed": parsed["formed"], "output": str(args.output.resolve())}))
    run(common + """
for(var row:rows){var a=row.getAsJsonObject().get("position").getAsString().split(", ");int x=Integer.parseInt(a[0]),z=Integer.parseInt(a[2]);l.setChunkForced(x>>4,z>>4,false);}
return "Temporary exhibit controller tickets released";
""")
    if parsed["formed"] != parsed["expected"]:
        raise SystemExit("Some exhibition structures are not formed")


if __name__ == "__main__":
    main()
