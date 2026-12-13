var s=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
var l=s.overworld();
for(int x=-15;x<=3;x++)for(int z=-5;z<=5;z++){l.getChunkAt(new net.minecraft.core.BlockPos(x*16,80,z*16));l.setChunkForced(x,z,true);}
return "Catalog chunks loaded; wait for entity deserialization before audit";
