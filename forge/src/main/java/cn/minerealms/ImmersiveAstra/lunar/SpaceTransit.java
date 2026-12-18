package cn.minerealms.ImmersiveAstra.lunar;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Target chunks are prepared by the caller; transfer preserves UUID and separately handles players. */
public final class SpaceTransit {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<Boolean> INTERNAL=ThreadLocal.withInitial(()->false);
    private SpaceTransit(){}
    public static boolean internal(){return INTERNAL.get();}
    public static void authorized(Runnable action){boolean old=INTERNAL.get();INTERNAL.set(true);try{action.run();}finally{INTERNAL.set(old);}}
    private record Rider(Entity entity, Vec3 departure) {}

    public static Entity move(Entity ship, ServerLevel target, Vec3 position) {
        if (!(ship.level() instanceof ServerLevel source) || ship.isRemoved()) return null;
        if (source == target) {
            ship.setPos(position);
            ship.setOldPosAndRot();
            return ship;
        }
        List<Rider> riders = ship.getPassengers().stream().map(rider -> new Rider(rider, rider.position())).toList();
        LOGGER.info("ASTRA_TRANSIT_BEGIN entity={} source={} target={} age={} position={} passengers={}",
                ship.getUUID(), source.dimension().location(), target.dimension().location(), ship.tickCount, position, riders.size());
        authorized(ship::ejectPassengers);
        var transferred = new ArrayList<Rider>(riders.size());
        // Keep the original hull available until all riders have reached the destination.
        for (var rider : riders) {
            Entity entity = rider.entity();
            if (!entity.isPassenger() && entity instanceof ServerPlayer player && ship instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity)
                cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.stageCarrierView(player,target,position);
            Entity next = entity.isPassenger() ? null : travel(entity, target, position);
            transferred.add(new Rider(next == null ? entity : next, rider.departure()));
            if (next == null || next.level() != target) {
                restoreCrew(ship, source, transferred, riders);
                LOGGER.warn("ASTRA_TRANSIT_REJECTED entity={} rider={} target={}", ship.getUUID(), entity.getUUID(),
                        target.dimension().location());
                return null;
            }
        }
        Entity moved = travel(ship, target, position);
        if (moved == null || moved.level() != target) {
            restoreCrew(ship, source, transferred, riders);
            LOGGER.warn("ASTRA_TRANSIT_REJECTED entity={} target={}", ship.getUUID(), target.dimension().location());
            return null;
        }
        moved.setPos(position);
        moved.setOldPosAndRot();
        for (var rider : transferred) mount(rider.entity(), moved);
        LOGGER.info("ASTRA_TRANSIT_END entity={} target={} sourceRemoved={} destinationRemoved={} registered={}",
                moved.getUUID(), target.dimension().location(), ship.isRemoved(), moved.isRemoved(), target.getEntity(moved.getUUID()) == moved);
        return moved;
    }

    private static void restoreCrew(Entity ship, ServerLevel source, List<Rider> transferred, List<Rider> original) {
        for (int index = 0; index < original.size(); index++) {
            var rider = index < transferred.size() ? transferred.get(index) : original.get(index);
            var entity = rider.entity();
            if (entity.level() != source) entity = travel(entity, source, rider.departure());
            if (entity != null) mount(entity, ship);
        }
    }

    private static void mount(Entity rider, Entity ship) {
        if (rider.getVehicle() != ship && (rider.level() != ship.level() || !rider.startRiding(ship, true))) {
            LOGGER.warn("Could not attach rider {} to spacecraft {}", rider.getUUID(), ship.getUUID());
        }
    }

    private static Entity travel(Entity entity, ServerLevel target, Vec3 position) {
        if (entity instanceof ServerPlayer player) {
            player.teleportTo(target, position.x, position.y, position.z, player.getYRot(), player.getXRot());
            return player.level() == target ? player : null;
        }
        var velocity = entity.getDeltaMovement();
        return entity.changeDimension(target, new ITeleporter() {
            @Override public PortalInfo getPortalInfo(Entity moving, ServerLevel level, Function<ServerLevel, PortalInfo> fallback) {
                return new PortalInfo(position, velocity, moving.getYRot(), moving.getXRot());
            }
            @Override public boolean isVanilla() { return false; }
        });
    }
}
