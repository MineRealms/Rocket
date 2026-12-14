package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.IA;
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
@Mod.EventBusSubscriber(modid=IA.MODID)
public final class HvFlightLeases {
    private record Lease(ResourceKey<Level> dimension,ChunkPos chunk){}
    private static final Map<UUID,Set<Lease>> LEASES=new HashMap<>();
    private static final Map<UUID,Set<Lease>> PREPARING=new HashMap<>();
    private HvFlightLeases(){}
    public static void init(){
        ForgeChunkManager.setForcedChunkLoadingCallback(IA.MODID,(level,helper)->{
            // Reconstruct exclusively from approved active missions after all levels exist.
            for(UUID id:List.copyOf(helper.getEntityTickets().keySet()))helper.removeAllTickets(id);
        });
    }
    private static void acquire(MinecraftServer server,UUID mission,Lease lease){
        ServerLevel level=server.getLevel(lease.dimension());if(level==null)return;
        if(LEASES.computeIfAbsent(mission,k->new HashSet<>()).add(lease))ForgeChunkManager.forceChunk(level,IA.MODID,mission,lease.chunk().x,lease.chunk().z,true,true);
    }
    private static Set<Lease> neighbourhood(ResourceKey<Level> dimension,ChunkPos center){Set<Lease> result=new HashSet<>();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)result.add(new Lease(dimension,new ChunkPos(center.x+x,center.z+z)));return result;}
    public static void prepare(HvRocketEntity rocket,ResourceKey<Level> target,ChunkPos pos){
        if(rocket.isRemoved()||rocket.missionId()==null||!(rocket.level() instanceof ServerLevel level))return;
        var pending=neighbourhood(target,pos);PREPARING.put(rocket.missionId(),pending);for(Lease lease:pending)acquire(level.getServer(),rocket.missionId(),lease);
    }
    public static void keep(HvRocketEntity rocket){
        if(rocket.isRemoved()||rocket.missionId()==null||!(rocket.level() instanceof ServerLevel level)
                ||rocket.computer().phase()==HvFlightComputer.Phase.PAD||rocket.computer().terminal())return;
        if (rocket.docked() && rocket.missionPurpose() == HvMissionPurpose.CREW && !rocket.isVehicle()) {
            release(level.getServer(), rocket.missionId());
            return;
        }
        Set<Lease> desired=neighbourhood(level.dimension(),rocket.chunkPosition());
        var pending=PREPARING.get(rocket.missionId());
        if(pending!=null){if(pending.stream().anyMatch(p->p.dimension().equals(level.dimension())))PREPARING.remove(rocket.missionId());else desired.addAll(pending);}
        var m=HvProgramData.get(level.getServer()).mission(rocket.missionId());if(m!=null)desired.add(new Lease(m.homeDimension,new ChunkPos(m.site)));
        for(Lease lease:desired)acquire(level.getServer(),rocket.missionId(),lease);
        Set<Lease> owned=LEASES.get(rocket.missionId());
        for(Lease old:List.copyOf(owned))if(!desired.contains(old)){ServerLevel world=level.getServer().getLevel(old.dimension());if(world!=null)ForgeChunkManager.forceChunk(world,IA.MODID,rocket.missionId(),old.chunk().x,old.chunk().z,false,true);owned.remove(old);}
    }
    public static void release(MinecraftServer server,UUID mission){
        if(mission==null)return;Set<Lease> leases=LEASES.remove(mission);if(leases==null)return;
        PREPARING.remove(mission);
        for(Lease lease:leases){ServerLevel level=server.getLevel(lease.dimension());if(level!=null)ForgeChunkManager.forceChunk(level,IA.MODID,mission,lease.chunk().x,lease.chunk().z,false,true);}
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event){if(event.getEntity() instanceof HvRocketEntity rocket&&!event.getLevel().isClientSide)keep(rocket);}
    @SubscribeEvent public static void started(ServerStartedEvent event){
        MinecraftServer server=event.getServer();
        for(var m:HvProgramData.get(server).missions())if(m.active&&!m.phase.equals("PAD")){
            acquire(server,m.id,new Lease(m.homeDimension,new ChunkPos(m.site)));
            ChunkPos current=new ChunkPos(BlockPos.containing(m.x,m.y,m.z));for(Lease lease:neighbourhood(m.dimension,current))acquire(server,m.id,lease);
            ServerLevel level=server.getLevel(m.dimension);if(level!=null)level.getChunk(current.x,current.z);
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||event.getServer().getTickCount()%20!=0)return;
        var data=HvProgramData.get(event.getServer());
        for(UUID id:List.copyOf(LEASES.keySet())){var m=data.mission(id);if(m==null||!m.active||m.phase.equals("PAD"))release(event.getServer(),id);}
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){LEASES.clear();PREPARING.clear();}
}
