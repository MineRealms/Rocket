package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Timed region tickets are renewed from the persistent manifest, including after a restart. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class S50FreightLeases extends SavedData {
    private record Lease(ResourceKey<Level> home,BlockPos pad,BlockPos launch,BlockPos berth){}
    private final Map<UUID,Lease> active=new LinkedHashMap<>();
    private static final TicketType<UUID> TICKET=TicketType.create("astra_s50_freight",Comparator.<UUID>naturalOrder(),80);
    private static S50FreightLeases get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(S50FreightLeases::load,S50FreightLeases::new,"astra_s50_freight");
    }
    static void begin(ServerLevel level, UUID id, BlockPos pad,BlockPos launch,BlockPos berth){
        var data=get(level.getServer());data.active.put(id,new Lease(level.dimension(),pad.immutable(),launch.immutable(),berth.immutable()));data.setDirty();
    }
    static void end(ServerLevel level,UUID id){var data=get(level.getServer());if(data.active.remove(id)!=null)data.setDirty();}
    private static void keep(ServerLevel level,BlockPos pos,UUID id){
        if(level==null)return;
        level.getChunkSource().addRegionTicket(TICKET,new ChunkPos(pos),3,id);
        level.resetEmptyTime();
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.START || e.getServer().getTickCount()%20!=0)return;
        var server=e.getServer();var data=get(server);
        data.active.forEach((id,l)->{
            var home=server.getLevel(l.home);keep(home,l.pad,id);keep(home,l.launch,id);keep(home,l.pad.offset(32,0,0),id);
            keep(server.getLevel(StationService.host(server)),l.berth,id);
        });
    }
    private static S50FreightLeases load(CompoundTag tag){
        var data=new S50FreightLeases();
        for(Tag entry:tag.getList("Flights",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)entry;
            var key=ResourceKey.create(Registries.DIMENSION,new ResourceLocation(t.getString("Home")));
            data.active.put(t.getUUID("Id"),new Lease(key,BlockPos.of(t.getLong("Pad")),BlockPos.of(t.getLong("Launch")),BlockPos.of(t.getLong("Berth"))));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag){
        var entries=new ListTag();active.forEach((id,l)->{
            var t=new CompoundTag();t.putUUID("Id",id);t.putString("Home",l.home.location().toString());
            t.putLong("Pad",l.pad.asLong());t.putLong("Launch",l.launch.asLong());t.putLong("Berth",l.berth.asLong());entries.add(t);
        });tag.put("Flights",entries);return tag;
    }
}
