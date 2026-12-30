package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import java.util.*;

/** Timed region tickets are renewed from the persistent manifest, including after a restart. */
@EventBusSubscriber(modid=Astra.MOD_ID)
public final class S50FreightLeases extends SavedData {
    private record Lease(ResourceKey<Level> home,BlockPos pad,BlockPos launch,BlockPos berth,boolean service){}
    private final Map<UUID,Lease> active=new LinkedHashMap<>();
    private static final TicketType<UUID> TICKET=TicketType.create("astra_s50_freight",Comparator.<UUID>naturalOrder(),80);
    private static S50FreightLeases get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(S50FreightLeases::new, S50FreightLeases::load), "astra_s50_freight");
    }
    static void begin(ServerLevel level, UUID id, BlockPos pad,BlockPos launch,BlockPos berth){
        var data=get(level.getServer());data.active.put(id,new Lease(level.dimension(),pad.immutable(),launch.immutable(),berth.immutable(),false));data.setDirty();
    }
    public static void beginService(ServerLevel level, UUID id, BlockPos pad, BlockPos launch, BlockPos berth) {
        var data = get(level.getServer());
        data.active.put(id, new Lease(level.dimension(), pad.immutable(), launch.immutable(), berth.immutable(), true));
        data.setDirty();
    }
    public static void end(ServerLevel level,UUID id){var data=get(level.getServer());if(data.active.remove(id)!=null)data.setDirty();}
    private static void keep(ServerLevel level,BlockPos pos,UUID id){
        if(level==null)return;
        level.getChunkSource().addRegionTicket(TICKET,new ChunkPos(pos),3,id);
        level.resetEmptyTime();
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Pre e){
        if(e.getServer().getTickCount()%20!=0)return;
        var server=e.getServer();var data=get(server);
        data.active.forEach((id,l)->{
            var home=server.getLevel(l.home);keep(home,l.pad,id);keep(home,l.launch,id);
            if (l.service) keep(server.getLevel(SpaceRuntime.host()),l.launch,id);
            else keep(home,l.pad.offset(32,0,0),id);
            keep(server.getLevel(SpaceRuntime.host()),l.berth,id);
        });
    }
    private static S50FreightLeases load(CompoundTag tag, HolderLookup.Provider registries){
        var data=new S50FreightLeases();
        for(Tag entry:tag.getList("Flights",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)entry;
            var key=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(t.getString("Home")));
            data.active.put(t.getUUID("Id"),new Lease(key,BlockPos.of(t.getLong("Pad")),BlockPos.of(t.getLong("Launch")),BlockPos.of(t.getLong("Berth")),t.getBoolean("Service")));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries){
        var entries=new ListTag();active.forEach((id,l)->{
            var t=new CompoundTag();t.putUUID("Id",id);t.putString("Home",l.home.location().toString());
            t.putLong("Pad",l.pad.asLong());t.putLong("Launch",l.launch.asLong());t.putLong("Berth",l.berth.asLong());t.putBoolean("Service",l.service);entries.add(t);
        });tag.put("Flights",entries);return tag;
    }
}
