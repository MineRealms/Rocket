var s=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
var p=s.getPlayerList().getPlayers().get(0);
var out=new com.google.gson.JsonObject();out.addProperty("player",p.getUUID().toString());
var rows=new com.google.gson.JsonArray();
for(var station:cn.minerealms.ImmersiveAstra.station.StationData.get(s).all()){
 var row=new com.google.gson.JsonObject();row.addProperty("name",station.name);row.addProperty("owner",station.owner.toString());row.addProperty("anchor",station.anchor().m_123344_());row.addProperty("accessible",station.accessible(p.getUUID()));row.addProperty("status",station.status.toString());rows.add(row);
}
out.add("stations",rows);return out;
