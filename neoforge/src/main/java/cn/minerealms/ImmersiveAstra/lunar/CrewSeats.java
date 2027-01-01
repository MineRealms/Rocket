package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

/** Server-authorized seats for non-player crew on crew capsules and landers. */
public final class CrewSeats {
    private static final String TICKET = "AstraCrewCaptain";

    private CrewSeats() {}

    public static boolean crew(Entity rider, UUID captain) {
        return rider != null && captain != null && rider instanceof PathfinderMob
                && rider.getPersistentData().hasUUID(TICKET)
                && captain.equals(rider.getPersistentData().getUUID(TICKET));
    }

    public static boolean free(Entity ship, Entity rider, UUID captain) {
        return crew(rider, captain) && ship.getPassengers().stream()
                .filter(passenger -> !(passenger instanceof Player)).count() < 2;
    }

    public static Vec3 seat(Entity ship, Entity passenger, boolean lander) {
        int index = 0;
        for (var occupant : ship.getPassengers()) {
            if (occupant == passenger) break;
            if (!(occupant instanceof Player)) index++;
        }
        return lander ? new Vec3(index == 0 ? -.68 : .68, .75, .48)
                : new Vec3(index == 0 ? -.8 : .8, .33, .83);
    }

    public static boolean board(ServerPlayer pilot, Entity worker, boolean execute) {
        if (!(worker instanceof PathfinderMob mob) || !worker.isAlive() || worker.level() != pilot.level()
                || mob.isLeashed()) return false;
        var ship = pilot.getVehicle();
        var captain = pilot.getUUID();
        if (ship == null) return false;
        if (worker.getVehicle() == ship) return crew(worker, captain);
        if (ship instanceof FlightRocket carrier) {
            if (!captain.equals(carrier.owner()) || !carrier.crewBoardingOpen() || !carrier.habitableCabin()
                    || worker.isPassenger() || Math.hypot(worker.getX() - ship.getX(), worker.getZ() - ship.getZ()) > 16
                    || Math.abs(worker.getY() - ship.getY()) > 90) return false;
        } else if (ship instanceof LunarCraftEntity lander) {
            if (!captain.equals(lander.owner()) || !lander.habitableCabin()) return false;
            if (worker.getVehicle() instanceof FlightRocket source) {
                if (!lander.waitingAtStation() || !source.docked() || !crew(worker, captain)
                        || !Objects.equals(source.stationId(), lander.stationId()) || !source.habitableCabin()) return false;
            } else if (worker.isPassenger() || lander.phase() != LunarCraftEntity.Phase.LANDED
                    || worker.distanceToSqr(lander) > 144) return false;
        } else return false;
        if (ship.getPassengers().stream().filter(passenger -> !(passenger instanceof Player)).count() >= 2) return false;
        if (!execute) return true;
        worker.getPersistentData().putUUID(TICKET, captain);
        return relocate(worker, ship);
    }

    private static boolean relocate(Entity rider, Entity ship) {
        var previous = rider.getVehicle();
        if (previous == ship) return true;
        if (previous != null) rider.stopRiding();
        if (rider.startRiding(ship, true)) {
            rider.fallDistance = 0;
            ship.positionRider(rider);
            return true;
        }
        if (previous != null) rider.startRiding(previous, true);
        else rider.getPersistentData().remove(TICKET);
        return false;
    }

    public static void follow(Entity from, Entity to, UUID captain) {
        for (var rider : List.copyOf(from.getPassengers()))
            if (free(to, rider, captain)) relocate(rider, to);
    }

    static FlightRocket carrier(ServerLevel level, UUID station, UUID captain, Vec3 berth) {
        return level.getEntitiesOfClass(FlightRocket.class, new AABB(berth, berth).inflate(128)).stream()
                .filter(ship -> ship.docked() && captain.equals(ship.owner()) && ship.habitableCabin()
                        && Objects.equals(station, ship.stationId()))
                .min(java.util.Comparator.comparingDouble(ship -> ship.distanceToSqr(berth))).orElse(null);
    }

    /** Validate every landing first so a blocked hatch cannot split the crew. */
    public static boolean disembark(Entity ship, Vec3 exit, boolean breathable) {
        if (!(ship.level() instanceof ServerLevel level)) return false;
        var landings = new LinkedHashMap<Entity, Vec3>();
        for (var rider : ship.getPassengers()) {
            if (rider instanceof Player) continue;
            Vec3 landing = null;
            for (var pos : BlockPos.withinManhattan(BlockPos.containing(exit), 4, 2, 4)) {
                if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                        || !level.getFluidState(pos.below()).isEmpty()
                        || breathable && !StationSystems.breathable(level, pos.above())) continue;
                var point = Vec3.atBottomCenterOf(pos);
                var box = rider.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(point);
                if (!level.noCollision(rider, box) || level.containsAnyLiquid(box)
                        || box.intersects(ship.getBoundingBox())
                        || rider instanceof PathfinderMob mob && net.minecraft.world.level.pathfinder.WalkNodeEvaluator
                                .getPathTypeStatic(mob, pos.mutable()) != net.minecraft.world.level.pathfinder.PathType.WALKABLE
                        || !level.getEntitiesOfClass(LivingEntity.class, box,
                                other -> other.isAlive() && !other.isSpectator() && other.getVehicle() != ship).isEmpty()
                        || landings.entrySet().stream().anyMatch(other -> other.getKey()
                                .getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(other.getValue())
                                .intersects(box))) continue;
                landing = point;
                break;
            }
            if (landing == null) return false;
            landings.put(rider, landing);
        }
        landings.forEach((rider, point) -> {
            rider.stopRiding();
            rider.moveTo(point.x, point.y, point.z, rider.getYRot(), 0);
            rider.setDeltaMovement(Vec3.ZERO);
            rider.fallDistance = 0;
        });
        return true;
    }

    public static boolean returnToSeat(Entity worker, Entity ship, UUID captain) {
        return ship instanceof LunarCraftEntity lander && lander.phase() == LunarCraftEntity.Phase.LANDED
                && lander.habitableCabin() && captain != null && captain.equals(lander.owner())
                && worker.distanceToSqr(lander) < 144 && free(lander, worker, captain)
                && relocate(worker, lander);
    }
}
