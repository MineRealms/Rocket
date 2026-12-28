package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/** Optional Bandfolk integration. The passenger owns target selection and the vehicle owns the weapon. */
final class RebelCrew {
    private static final ResourceLocation REBEL = ResourceLocation.fromNamespaceAndPath("bandfolk", "rebel");

    static boolean operator(Entity entity) {
        return entity instanceof Mob && entity.isAlive() && REBEL.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }

    static boolean fire(ServerLevel level, Entity vehicle, Mob operator) {
        var target = operator.getTarget();
        if (target == null || !target.isAlive() || !operator.canAttack(target) || target.isSpectator()
                || operator.distanceToSqr(target) > AirWeapons.FIELD_RANGE * AirWeapons.FIELD_RANGE) return false;
        var start = vehicle instanceof ArmoredVehicle ? vehicle.position().add(0, ArmoredVehicle.GUN_HEIGHT, 0)
                : operator.getEyePosition();
        Vec3 axis = target.getBoundingBox().getCenter().subtract(start).normalize();
        float yaw = (float)Math.toDegrees(Math.atan2(-axis.x, axis.z));
        float pitch = (float)-Math.toDegrees(Math.atan2(axis.y, axis.horizontalDistance()));
        if (vehicle instanceof MountedGun) {
            if (!MountedGun.inArc(false, pitch)) return false;
            vehicle.setYRot(yaw);
            vehicle.setXRot(pitch);
        } else if (!ArmoredVehicle.inArc(pitch)) return false;
        operator.setYHeadRot(yaw);
        operator.setYRot(yaw);
        operator.setXRot(pitch);
        // Abort for walls, other rebels and other vehicles between the muzzle and the target.
        if (AirWeapons.aim(level, vehicle, operator, axis, AirWeapons.FIELD_RANGE).hit() != target) return false;
        AirWeapons.shoot(level, vehicle, operator, axis, AirWeapons.FIELD_RANGE, AirWeapons.FIELD_DAMAGE);
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, vehicle.position(), GameEvent.Context.of(operator));
        return true;
    }

    // Follow the level apron between two turnarounds, reversing the tracks rather
    // than turning into the rock face. The anchor survives chunk unloads.
    static float patrol(ArmoredVehicle car) {
        boolean x = car.getTags().contains("bandfolk_patrol_x");
        if (!x && !car.getTags().contains("bandfolk_patrol_z")) return 0;
        var data = car.getPersistentData();
        if (!data.contains("RebelGarage")) data.putLong("RebelGarage", car.blockPosition().asLong());
        var home = BlockPos.of(data.getLong("RebelGarage"));
        double distance = x ? car.getX() - home.getX() - .5 : car.getZ() - home.getZ() - .5;
        boolean reverse = data.getBoolean("RebelReverse");
        if (reverse ? distance <= -13 : distance >= 13) reverse = !reverse;
        if (car.horizontalCollision && Math.abs(distance) < 13) reverse = !reverse;
        data.putBoolean("RebelReverse", reverse);
        int step = reverse ? -3 : 3;
        var ahead = car.blockPosition().offset(x ? step : 0, -1, x ? 0 : step);
        if (!car.level().hasChunkAt(ahead)) return 0;
        if (!car.level().getBlockState(ahead).isFaceSturdy(car.level(), ahead, net.minecraft.core.Direction.UP)) {
            data.putBoolean("RebelReverse", !reverse);
            return 0;
        }
        return reverse ? -.65f : .40f;
    }
}
