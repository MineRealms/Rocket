package cn.minerealms.ImmersiveAstra.transition;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;

import java.util.function.Function;

/** Forge dimension transfer with an explicit pose and no generated portal or teleport sound. */
final class FlightTeleporter implements ITeleporter {
    private final Vec3 position;
    private final Vec3 velocity;
    private final float yaw;
    private final float pitch;
    private final Entity stagedVehicle;

    FlightTeleporter(Vec3 position, Vec3 velocity, float yaw, float pitch, Entity stagedVehicle) {
        this.position = position;
        this.velocity = velocity;
        this.yaw = yaw;
        this.pitch = pitch;
        this.stagedVehicle = stagedVehicle;
    }

    @Override public PortalInfo getPortalInfo(Entity entity, ServerLevel destination,
                                              Function<ServerLevel, PortalInfo> defaultPortalInfo) {
        return new PortalInfo(position, velocity, yaw, pitch);
    }

    @Override public Entity placeEntity(Entity entity, ServerLevel current, ServerLevel destination,
                                        float yaw, Function<Boolean, Entity> repositionEntity) {
        if (stagedVehicle == null) return repositionEntity.apply(false);
        destination.addDuringTeleport(stagedVehicle);
        return stagedVehicle;
    }

    @Override public boolean playTeleportSound(net.minecraft.server.level.ServerPlayer player,
                                               ServerLevel source, ServerLevel destination) { return false; }
    @Override public boolean isVanilla() { return false; }
}
