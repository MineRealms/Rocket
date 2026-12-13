var s=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
var p=s.getPlayerList().getPlayers().get(0);
var station=cn.minerealms.ImmersiveAstra.station.StationData.get(s).owned(p.getUUID()).stream().filter(v->v.name.equals("Showcase Orbital Headquarters")).findFirst().orElseThrow();
var orbit=s.m_129880_(cn.minerealms.ImmersiveAstra.station.StationService.host(s));
p.teleportTo(orbit,110592.5,135,36864.5,0,0);
return "Headquarters visited; accessible="+station.accessible(p.getUUID())+" current="+cn.minerealms.ImmersiveAstra.station.StationService.current(p).name;
