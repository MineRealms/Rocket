package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Arrays;

/** Restrict world packets to the recipient's current physical site. */
public final class StationPackets {
    private StationPackets() {}

    public static boolean tracks(ServerPlayer player, Entity entity) {
        return entity == player || entity != null && entity.level() == player.level()
                && (ownLift(player,entity.getId()) || visible(player,entity.getX(),entity.getY(),entity.getZ()));
    }

    private static boolean ownLift(ServerPlayer player, int entity) {
        return player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin
                && cabin.getId() == entity;
    }

    private static boolean tracks(ServerPlayer player, int entity) {
        return entity == player.getId() || tracks(player,player.level().getEntity(entity));
    }

    private static boolean visible(ServerPlayer player, double x, double y, double z) {
        return StationGuard.visible(player,x,y,z);
    }

    private static boolean visible(ServerPlayer player, BlockPos pos) {
        return visible(player,pos.getX(),pos.getY(),pos.getZ());
    }

    public static boolean allow(ServerPlayer player, Packet<?> packet) {
        if (!cn.minerealms.ImmersiveAstra.space.SpaceRuntime.inSpace(player.level())) return true;
        if (packet instanceof ClientboundLevelChunkWithLightPacket p) return StationGuard.chunkVisible(player,p.getX(),p.getZ());
        if (packet instanceof ClientboundLightUpdatePacket p) return StationGuard.chunkVisible(player,p.getX(),p.getZ());
        if (packet instanceof ClientboundBlockUpdatePacket p) return visible(player,p.getPos());
        if (packet instanceof ClientboundBlockEntityDataPacket p) return visible(player,p.getPos());
        if (packet instanceof ClientboundBlockEventPacket p) return visible(player,p.getPos());
        if (packet instanceof ClientboundBlockDestructionPacket p) return visible(player,p.getPos());
        if (packet instanceof ClientboundLevelEventPacket p) return visible(player,p.getPos());
        if (packet instanceof ClientboundSectionBlocksUpdatePacket p) {
            boolean[] allowed = {true};
            p.runUpdates((pos,state) -> { if (allowed[0] && !visible(player,pos)) allowed[0] = false; });
            return allowed[0];
        }
        if (packet instanceof ClientboundAddEntityPacket p) return ownLift(player,p.getId()) || visible(player,p.getX(),p.getY(),p.getZ());
        if (packet instanceof ClientboundSoundPacket p) return visible(player,p.getX(),p.getY(),p.getZ());
        if (packet instanceof ClientboundSoundEntityPacket p) return tracks(player,p.getId());
        if (packet instanceof ClientboundLevelParticlesPacket p) return visible(player,p.getX(),p.getY(),p.getZ());
        if (packet instanceof ClientboundExplodePacket p) return visible(player,p.getX(),p.getY(),p.getZ())
                && p.getToBlow().stream().allMatch(pos -> visible(player,pos));
        if (packet instanceof ClientboundMoveEntityPacket p) return tracks(player,p.getEntity(player.level()));
        if (packet instanceof ClientboundTeleportEntityPacket p) return ownLift(player,p.getId()) || visible(player,p.getX(),p.getY(),p.getZ());
        if (packet instanceof ClientboundSetEntityDataPacket p) return tracks(player,p.id());
        if (packet instanceof ClientboundSetEntityMotionPacket p) return tracks(player,p.getId());
        if (packet instanceof ClientboundSetEquipmentPacket p) return tracks(player,p.getEntity());
        if (packet instanceof ClientboundEntityEventPacket p) return tracks(player,p.getEntity(player.level()));
        if (packet instanceof ClientboundRotateHeadPacket p) return tracks(player,p.getEntity(player.level()));
        if (packet instanceof ClientboundTakeItemEntityPacket p) return tracks(player,p.getItemId()) && tracks(player,p.getPlayerId());
        if (packet instanceof ClientboundSetPassengersPacket p) return tracks(player,p.getVehicle())
                && Arrays.stream(p.getPassengers()).allMatch(id -> tracks(player,id));
        if (packet instanceof ClientboundBundlePacket p) {
            for (var sub : p.subPackets()) if (!allow(player,sub)) return false;
        }
        return true;
    }
}
