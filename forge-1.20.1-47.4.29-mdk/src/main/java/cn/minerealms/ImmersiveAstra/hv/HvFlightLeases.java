package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Mission-owned ticking tickets survive player absence; the saved ledger restores them at startup. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class HvFlightLeases {
    private record Lease(ResourceKey<Level> dimension,ChunkPos chunk){}
    private static final Map<UUID,Set<Lease>> LEASES=new HashMap<>();
    private HvFlightLeases(){}
    public static void init(){
        ForgeChunkManager.setForcedChunkLoadingCallback(ExampleMod.MODID,(level,helper)->{
            // Reconstruct exclusively from approved active missions after all levels exist.
            for(UUID id:List.copyOf(helper.getEntityTickets().keySet()))helper.removeAllTickets(id);
        });
    }
    private static void acquire(MinecraftServer server,UUID mission,Lease lease){
        ServerLevel level=server.getLevel(lease.dimension());if(level==null)return;
        if(LEASES.computeIfAbsent(mission,k->new HashSet<>()).add(lease))ForgeChunkManager.forceChunk(level,ExampleMod.MODID,mission,lease.chunk().x,lease.chunk().z,true,true);
    }
    public static void prepare(HvRocketEntity rocket,ResourceKey<Level> target,ChunkPos pos){if(rocket.missionId()!=null&&rocket.level() instanceof ServerLevel level)acquire(level.getServer(),rocket.missionId(),new Lease(target,pos));}
    public static void keep(HvRocketEntity rocket){
        if(rocket.missionId()==null||!(rocket.level() instanceof ServerLevel level)||rocket.computer().terminal())return;
        acquire(level.getServer(),rocket.missionId(),new Lease(level.dimension(),rocket.chunkPosition()));
        var m=HvProgramData.get(level.getServer()).mission(rocket.missionId());if(m!=null)acquire(level.getServer(),m.id,new Lease(m.homeDimension,new ChunkPos(m.site)));
    }
    public static void release(MinecraftServer server,UUID mission){
        if(mission==null)return;Set<Lease> leases=LEASES.remove(mission);if(leases==null)return;
        for(Lease lease:leases){ServerLevel level=server.getLevel(lease.dimension());if(level!=null)ForgeChunkManager.forceChunk(level,ExampleMod.MODID,mission,lease.chunk().x,lease.chunk().z,false,true);}
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event){if(event.getEntity() instanceof HvRocketEntity rocket&&!event.getLevel().isClientSide)keep(rocket);}
    @SubscribeEvent public static void started(ServerStartedEvent event){
        MinecraftServer server=event.getServer();
        for(var m:HvProgramData.get(server).missions())if(m.active){
            acquire(server,m.id,new Lease(m.homeDimension,new ChunkPos(m.site)));
            ChunkPos current=new ChunkPos(BlockPos.containing(m.x,m.y,m.z));acquire(server,m.id,new Lease(m.dimension,current));
            ServerLevel level=server.getLevel(m.dimension);if(level!=null)level.getChunk(current.x,current.z);
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||event.getServer().getTickCount()%20!=0)return;
        var data=HvProgramData.get(event.getServer());
        for(UUID id:List.copyOf(LEASES.keySet())){var m=data.mission(id);if(m==null||!m.active)release(event.getServer(),id);}
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){LEASES.clear();}
}
