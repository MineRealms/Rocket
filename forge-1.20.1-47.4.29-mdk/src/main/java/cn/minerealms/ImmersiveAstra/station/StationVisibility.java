package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import java.util.*;

/** Immutable reservations are published on the server thread before outbound packet filtering. */
public final class StationVisibility {
    private static volatile Map<UUID,List<StationRegions.Region>> reservations=Map.of();
    private static volatile ResourceKey<Level> host;
    private StationVisibility(){}
    public static void publish(MinecraftServer server){
        Map<UUID,List<StationRegions.Region>> next=new HashMap<>();
        for(var s:StationData.get(server).all()){
            var region=StationRegions.at(s.slot);
            next.computeIfAbsent(s.owner,k->new ArrayList<>()).add(region);
            for(UUID guest:s.elevatorGuests())next.computeIfAbsent(guest,k->new ArrayList<>()).add(region);
        }
        next.replaceAll((k,v)->List.copyOf(v));reservations=Map.copyOf(next);host=StationService.host(server);
    }
    public static boolean visible(ServerPlayer player,double x,double z){
        if(!player.level().dimension().equals(host))return true;
        for(var r:reservations.getOrDefault(player.getUUID(),List.of()))if(r.contains(player.getX(),player.getZ()))return r.contains(x,z);
        return false;
    }
    public static boolean packet(ServerPlayer player,Packet<?> packet){
        if(!player.level().dimension().equals(host))return true;
        if(packet instanceof ClientboundLevelChunkWithLightPacket p)return visible(player,p.getX()*16d+8,p.getZ()*16d+8);
        if(packet instanceof ClientboundLightUpdatePacket p)return visible(player,p.getX()*16d+8,p.getZ()*16d+8);
        if(packet instanceof ClientboundBlockUpdatePacket p)return visible(player,p.getPos().getX(),p.getPos().getZ());
        if(packet instanceof ClientboundAddEntityPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundAddPlayerPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundSoundPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundLevelParticlesPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundMoveEntityPacket p){var e=p.getEntity(player.level());return e==null||e==player||visible(player,e.getX(),e.getZ());}
        if(packet instanceof ClientboundTeleportEntityPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundBundlePacket p){for(Packet<?> sub:p.subPackets())if(!packet(player,sub))return false;}
        return true;
    }
    public static void clear(){reservations=Map.of();host=null;}
}
