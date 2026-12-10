package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Immutable reservations are published on the server thread before outbound packet filtering. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class StationVisibility {
    private record Reservations(ResourceKey<Level> host,int version,Map<Integer,Set<UUID>> access){}
    private static final Reservations EMPTY=new Reservations(null,-1,Map.of());
    private static volatile Reservations reservations=EMPTY;
    private StationVisibility(){}
    public static boolean isStationHost(Level level) { return level.dimension().equals(reservations.host()); }
    public static void publish(MinecraftServer server){
        var host=StationService.host(server);
        var data=StationData.get(server);
        if(host.equals(reservations.host())&&data.reservationVersion()==reservations.version())return;
        Map<Integer,Set<UUID>> next=new HashMap<>();
        for(var station:data.all()){
            var access=new HashSet<>(station.elevatorGuests());
            access.add(station.owner);
            next.put(station.slot,Set.copyOf(access));
        }
        reservations=new Reservations(host,data.reservationVersion(),Map.copyOf(next));
    }
    public static boolean visible(ServerPlayer player,double x,double z){
        var snapshot=reservations;
        if(!player.level().dimension().equals(snapshot.host()))return true;
        int slot=StationRegions.slotAt(player.getX(),player.getZ());
        return slot>=0&&slot==StationRegions.slotAt(x,z)&&snapshot.access().getOrDefault(slot,Set.of()).contains(player.getUUID());
    }
    private static boolean visible(ServerPlayer player,BlockPos pos){
        return visible(player,pos.getX(),pos.getZ());
    }
    public static boolean tracks(ServerPlayer player,Entity entity){
        return entity==player||entity!=null&&entity.level()==player.level()&&visible(player,entity.getX(),entity.getZ());
    }
    private static boolean visibleEntity(ServerPlayer player,int id){
        return id==player.getId()||tracks(player,player.level().getEntity(id));
    }
    public static boolean packet(ServerPlayer player,Packet<?> packet){
        if(!player.level().dimension().equals(reservations.host()))return true;
        if(packet instanceof ClientboundLevelChunkWithLightPacket p)return visible(player,p.getX()*16d+8,p.getZ()*16d+8);
        if(packet instanceof ClientboundLightUpdatePacket p)return visible(player,p.getX()*16d+8,p.getZ()*16d+8);
        if(packet instanceof ClientboundBlockUpdatePacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundBlockEntityDataPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundBlockEventPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundBlockDestructionPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundLevelEventPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundSectionBlocksUpdatePacket p){
            boolean[] allowed={true};
            p.runUpdates((pos,state)->{if(allowed[0]&&!visible(player,pos))allowed[0]=false;});
            return allowed[0];
        }
        if(packet instanceof ClientboundAddEntityPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundAddPlayerPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundSoundPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundSoundEntityPacket p)return visibleEntity(player,p.getId());
        if(packet instanceof ClientboundLevelParticlesPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundExplodePacket p)
            return visible(player,p.getX(),p.getZ())&&p.getToBlow().stream().allMatch(pos->visible(player,pos));
        if(packet instanceof ClientboundMoveEntityPacket p)return tracks(player,p.getEntity(player.level()));
        if(packet instanceof ClientboundTeleportEntityPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundSetEntityDataPacket p)return visibleEntity(player,p.id());
        if(packet instanceof ClientboundSetEntityMotionPacket p)return visibleEntity(player,p.getId());
        if(packet instanceof ClientboundSetEquipmentPacket p)return visibleEntity(player,p.getEntity());
        if(packet instanceof ClientboundEntityEventPacket p)return tracks(player,p.getEntity(player.level()));
        if(packet instanceof ClientboundRotateHeadPacket p)return tracks(player,p.getEntity(player.level()));
        if(packet instanceof ClientboundTakeItemEntityPacket p)return visibleEntity(player,p.getItemId())&&visibleEntity(player,p.getPlayerId());
        if(packet instanceof ClientboundSetPassengersPacket p)
            return visibleEntity(player,p.getVehicle())&&Arrays.stream(p.getPassengers()).allMatch(id->visibleEntity(player,id));
        if(packet instanceof ClientboundBundlePacket p){for(Packet<?> sub:p.subPackets())if(!packet(player,sub))return false;}
        return true;
    }
    @SubscribeEvent public static void rightClickBlock(PlayerInteractEvent.RightClickBlock event){
        if(event.getEntity() instanceof ServerPlayer player&&!visible(player,event.getPos()))event.setCanceled(true);
    }
    @SubscribeEvent public static void breakBlock(BlockEvent.BreakEvent event){
        if(event.getPlayer() instanceof ServerPlayer player&&!visible(player,event.getPos()))event.setCanceled(true);
    }
    @SubscribeEvent public static void placeBlock(BlockEvent.EntityPlaceEvent event){
        if(!(event.getEntity() instanceof ServerPlayer player))return;
        if(!visible(player,event.getPos())||event instanceof BlockEvent.EntityMultiPlaceEvent multi
                &&multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot->!visible(player,snapshot.getPos())))event.setCanceled(true);
    }
    @SubscribeEvent public static void interact(PlayerInteractEvent.EntityInteract event){
        if(event.getEntity() instanceof ServerPlayer player&&!tracks(player,event.getTarget()))event.setCanceled(true);
    }
    @SubscribeEvent public static void interactSpecific(PlayerInteractEvent.EntityInteractSpecific event){
        if(event.getEntity() instanceof ServerPlayer player&&!tracks(player,event.getTarget()))event.setCanceled(true);
    }
    @SubscribeEvent public static void attack(AttackEntityEvent event){
        if(event.getEntity() instanceof ServerPlayer player&&!tracks(player,event.getTarget()))event.setCanceled(true);
    }
    @SubscribeEvent public static void pickup(EntityItemPickupEvent event){
        if(event.getEntity() instanceof ServerPlayer player&&!tracks(player,event.getItem()))event.setCanceled(true);
    }
    public static void clear(){reservations=EMPTY;}
}
