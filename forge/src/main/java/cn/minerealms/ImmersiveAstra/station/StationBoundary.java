package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions.Area;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

final class StationBoundary {
    private record SafePoint(StationData.Station station, Entity vehicle, Vec3 feet, Vec3 vehiclePos) {}
    private static final Map<ServerPlayer, SafePoint> safe =
            java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<ServerPlayer, Integer> transitions =
            java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final String[] SIDES = {"east", "west", "south", "north"};

    private StationBoundary() {}

    private static void forget(ServerPlayer player) {
        safe.remove(player);
        transitions.remove(player);
    }
    static void allowTransition(ServerPlayer player) {
        transitions.put(player,player.server.getTickCount()+3);
    }
    private static boolean transitionAllowed(ServerPlayer player) {
        return player.server.getTickCount() <= transitions.getOrDefault(player,-1);
    }
    static Vec3 packetPosition(ServerPlayer player) {
        var before = safe.get(player);
        return before != null && !transitionAllowed(player) ? before.feet() : player.position();
    }
    static void clear() {
        safe.clear();
        transitions.clear();
    }

    static void tick(ServerPlayer player, ServerLevel level) {
        if (player.level() != level || !player.isAlive() || player.isSpectator()) {
            forget(player);
            return;
        }
        var station = StationService.current(player);
        var before = safe.get(player);
        var vehicle = player.getRootVehicle();
        AABB box = player.getBoundingBox().minmax(vehicle.getBoundingBox());
        for (var passenger : vehicle.getIndirectPassengers()) box = box.minmax(passenger.getBoundingBox());

        boolean allowed = station != null && station.accessible(player.getUUID());
        var area = station == null ? null : new Area(station.anchor().getX(), station.anchor().getZ());
        boolean fits = area != null && area.containsBox(box.minX,box.minZ,box.maxX,box.maxZ);
        boolean publicOrbit = StationService.publicOrbit(player.getX(), player.getZ());
        boolean changed = before != null && station != before.station();
        if (before != null && (changed && !transitionAllowed(player)
                || (station != null ? !allowed || !fits : !publicOrbit))) {
            if (before.station() != null && !before.station().accessible(player.getUUID())) {
                forget(player);
                StationService.evacuate(player, level);
            } else restore(player, vehicle, before);
            return;
        }
        if (changed) transitions.remove(player);
        if (station == null) {
            if (publicOrbit) {
                safe.put(player, new SafePoint(null, vehicle, player.position(), vehicle.position()));
            }
            return;
        }
        if (!allowed || !fits) {
            StationService.evacuate(player, level);
            return;
        }
        safe.put(player, new SafePoint(station, vehicle, player.position(), vehicle.position()));
        enforceApproach(player, vehicle, box, area);
    }

    private static void enforceApproach(ServerPlayer player, Entity vehicle, AABB box, Area area) {
        int side = area.nearestSide(box.minX,box.minZ,box.maxX,box.maxZ);
        double distance = area.distance(box.minX,box.minZ,box.maxX,box.maxZ,side);
        if (distance >= 64) return;
        if (player.tickCount % 20 == 0) {
            player.displayClientMessage(Component.translatable("immersiveastra.station.boundary",
                    Component.translatable("immersiveastra.station.boundary." + SIDES[side]), (int)Math.floor(distance)), true);
        }
        var motion = vehicle.getDeltaMovement();
        var limited = new Vec3(area.dampAxis(motion.x,box.minX,box.maxX,true), motion.y,
                area.dampAxis(motion.z,box.minZ,box.maxZ,false));
        if (!limited.equals(motion)) {
            vehicle.setDeltaMovement(limited);
            vehicle.hurtMarked = true;
        }
    }

    private static void restore(ServerPlayer player, Entity vehicle, SafePoint before) {
        if (vehicle == before.vehicle() && vehicle != player) {
            vehicle.setPos(before.vehiclePos());
            vehicle.setDeltaMovement(0,0,0);
            vehicle.fallDistance = 0;
            vehicle.hurtMarked = true;
            player.setPos(before.feet());
        } else {
            SpaceTransit.authorized(player::stopRiding);
            player.teleportTo(before.feet().x, before.feet().y, before.feet().z);
        }
        player.setDeltaMovement(0,0,0);
        player.fallDistance = 0;
        player.hurtMarked = true;
    }
}
