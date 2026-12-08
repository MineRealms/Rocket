"""Read-only provider contract checks in the isolated, running GCYR test profile."""
import json
import re

from launch_debris_trace import server
from launch_complex_suite import client, ROOT


BASE = "cn.minerealms.ImmersiveAstra."


def java(code):
    for short, name in {"SERVICE": "platform.forge.IntegrationService",
                        "SNAPSHOT": "core.feature.IntegrationSnapshot",
                        "CATALOG": "core.body.BodyCatalog", "BODY": "core.body.BodyDefinition",
                        "DESTINATION": "core.body.DestinationResolver",
                        "PROVIDER": "compat.gcyr.GcyrPlanetProvider",
                        "PLANETS": "dimension.PlanetRegistry",
                        "VISUALS": "client.render.EarthOrbitVisuals"}.items():
        code = code.replace("@" + short + "@", BASE + name)
    # These belong to project records/services, never Minecraft's name-only SRG mapping.
    project_methods = (
        "serverSnapshot clientSnapshot profile backend ready catalog load save hash bindings "
        "provider body id checkExistingBindings discover binding counterpart dimension surface "
        "identity threshold route boundary orbitEntryY sourceBoundaryY targetBoundaryY "
        "environment clientEnvironment gravity orbitLike skyEffects earthVisuals fromItem "
        "epoch revision orbit solidSurface atmosphere"
    ).split()
    return re.sub(
        r"\.(" + "|".join(project_methods) + r")\s*\(", r".\1/**/(", code)


SERVER = r'''
var snap=@SERVICE@.serverSnapshot();
if(snap==null||!snap.profile().backend().equals("gcyr")||!@SERVICE@.ready(p))
 throw new IllegalStateException("GCYR snapshot/acknowledgement required");
var catalog=snap.catalog();
// Comments before parentheses protect project methods from the probe's name-based SRG mapper.
var restored=@SNAPSHOT@.load/**/(snap.save/**/());
if(!restored.catalog().hash().equals(catalog.hash()))throw new IllegalStateException("NBT hash mismatch");
var entries=new java.util.ArrayList<>(catalog.bindings());entries.add(entries.get(0));
boolean duplicate=false,migration=false,nan=false;
try{new @CATALOG@(entries);}catch(IllegalArgumentException expected){duplicate=true;}
var gcyr=catalog.bindings().stream().filter(b->b.provider().equals("gcyr")).toList();
if(gcyr.isEmpty())throw new IllegalStateException("No GCYR bindings");
var removed=gcyr.get(0).body().id();
var reduced=new @CATALOG@(catalog.bindings().stream().filter(b->!(b.provider().equals("gcyr")&&b.body().id().equals(removed))).toList());
try{reduced.checkExistingBindings(catalog);}catch(IllegalStateException expected){migration=true;}
try{new @BODY@(removed,Double.NaN,1,0,false,false,0,false);}catch(IllegalArgumentException expected){nan=true;}
if(!duplicate||!migration||!nan)throw new IllegalStateException("Validation guards failed");
var adapter=new @PROVIDER@().discover();var rows=new com.google.gson.JsonArray();
boolean luna=false,mars=false;String earthOrbit="";
for(var b:gcyr){
 var other=catalog.binding(b.counterpart(),"gcyr");
 if(other==null||!other.counterpart().equals(b.dimension())||other.surface()==b.surface()||!other.body().equals(b.body()))
  throw new IllegalStateException("Unpaired "+b.identity());
 double boundary=b.surface()?Math.max(600,snap.threshold()):600;
 var route=catalog.route(b.dimension(),b.counterpart(),snap.threshold());
 if(b.boundary(snap.threshold())!=boundary||b.orbitEntryY()!=600||route==null
    ||route.sourceBoundaryY()!=boundary||route.targetBoundaryY()!=600)
  throw new IllegalStateException("Route boundary mismatch "+b.identity());
 var imported=adapter.stream().filter(a->a.dimension().equals(b.dimension())).findFirst().orElseThrow();
 var environment=@PLANETS@.environment(b.dimension());
 // Overworld keeps the existing first (builtin) catalog binding's environment.
 var selected=catalog.binding(b.dimension());
 double gravity=selected.surface()?selected.body().gravity():0;
 if(!b.dimension().location().toString().equals("minecraft:overworld")
    &&gravity!=(b.surface()?imported.body().gravity():0))throw new IllegalStateException("Adapter gravity mismatch "+b.identity());
 if(environment==null||environment.gravity()!=gravity||environment.orbitLike()==b.surface()
    ||!environment.skyEffects().equals(b.dimension().location()))throw new IllegalStateException("Environment mismatch "+b.identity());
 String dimension=b.dimension().location().toString();
 luna|=dimension.equals("gcyr:luna");mars|=dimension.equals("gcyr:mars");
 if(!b.surface()&&b.earthVisuals())earthOrbit=dimension;
 var row=new com.google.gson.JsonObject();row.addProperty("dimension",dimension);
 row.addProperty("surface",b.surface());row.addProperty("boundary",boundary);row.addProperty("gravity",gravity);rows.add(row);
}
if(!luna||!mars||earthOrbit.isEmpty())throw new IllegalStateException("Missing luna/mars/Earth orbit");
var chipItem=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue/**/(new net.minecraft.resources.ResourceLocation("gcyr:id_chip"));
if(chipItem==null)throw new IllegalStateException("Missing GCYR chip item");
var chip=new net.minecraft.world.item.ItemStack(chipItem);
chip.m_41784_().m_128359_("gcyr:current_planet",earthOrbit);
var known=@DESTINATION@.fromItem(chip);
if(known==null||!known.location().toString().equals(earthOrbit))throw new IllegalStateException("Known chip rejected");
for(String invalid:new String[]{"gcyr:unknown_provider_probe","INVALID ID!"}){
 chip.m_41784_().m_128359_("gcyr:current_planet",invalid);
 if(@DESTINATION@.fromItem(chip)!=null)throw new IllegalStateException("Invalid chip accepted: "+invalid);
}
var out=new com.google.gson.JsonObject();out.addProperty("epoch",snap.epoch().toString());
out.addProperty("revision",snap.revision());out.addProperty("hash",catalog.hash());
out.addProperty("profile",snap.profile().toString());out.addProperty("earthVisuals",snap.profile().earthVisuals());
out.addProperty("earthOrbit",earthOrbit);out.addProperty("ready",true);
out.addProperty("duplicateRejected",duplicate);out.addProperty("migrationRejected",migration);out.addProperty("nanRejected",nan);
out.addProperty("chipChecks",true);out.addProperty("roundtrip",true);out.add("bindings",rows);reply.complete(out.toString());
'''

CLIENT = r'''
var snap=@SERVICE@.clientSnapshot();
if(snap==null)throw new IllegalStateException("Missing client integration snapshot");
var orbit=snap.catalog().bindings().stream().filter(b->b.provider().equals("gcyr")&&!b.surface()&&b.earthVisuals()).findFirst().orElseThrow();
var environment=@PLANETS@.clientEnvironment(orbit.dimension());
if(environment==null)throw new IllegalStateException("Missing client orbit environment");
var out=new com.google.gson.JsonObject();out.addProperty("epoch",snap.epoch().toString());
out.addProperty("revision",snap.revision());out.addProperty("hash",snap.catalog().hash());out.addProperty("profile",snap.profile().toString());
out.addProperty("earthOrbit",orbit.dimension().location().toString());out.addProperty("orbitVisual",@VISUALS@.orbit(orbit.dimension()));
out.addProperty("gravity",environment.gravity());out.addProperty("orbitLike",environment.orbitLike());
out.addProperty("solidSurface",environment.solidSurface());out.addProperty("atmosphere",environment.atmosphere());
out.addProperty("effects",environment.skyEffects().toString());reply.complete(out.toString());
'''


def main():
    report = {"result": "FAIL"}
    output = ROOT / ".local-cache/provider-contract-validation.json"
    try:
        report["server"] = server(java(SERVER))
        report["client"] = client(java(CLIENT))
        authoritative, received = report["server"], report["client"]
        for key in ("epoch", "revision", "hash", "profile", "earthOrbit"):
            assert authoritative[key] == received[key], (key, authoritative[key], received[key])
        assert received["orbitVisual"] == authoritative["earthVisuals"], received
        assert received["gravity"] == 0 and received["orbitLike"], received
        assert not received["solidSurface"] and not received["atmosphere"], received
        assert received["effects"] == authoritative["earthOrbit"], received
        report["result"] = "PASS"
    except Exception as error:
        report["error"] = str(error)
        raise
    finally:
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        summary = {key: value for key, value in report.items() if key not in ("server", "client")}
        summary.update({side: {key: value for key, value in report[side].items() if key != "bindings"}
                        for side in ("server", "client") if side in report})
        print(json.dumps(summary, indent=2), flush=True)


if __name__ == "__main__":
    main()
