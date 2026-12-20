package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Two additional, non-pilot seats. Only the dispatcher can issue a ticket. */
public final class CrewSeats {
    private static final String TICKET = "AstraCrewCaptain";
    private CrewSeats() {}

    public static boolean crew(Entity rider, UUID captain) {
        return rider instanceof Villager && rider.getPersistentData().hasUUID(TICKET)
                && rider.getPersistentData().getUUID(TICKET).equals(captain);
    }

    public static boolean free(Entity ship, Entity rider, UUID captain) {
        return crew(rider, captain) && ship.getPassengers().stream().filter(p -> !(p instanceof Player)).count()<2;
    }

    public static Vec3 seat(Entity ship,Entity passenger,boolean lunar) {
        int index = 0;
        for (var occupant : ship.getPassengers()) {
            if (occupant == passenger) break;
            if (!(occupant instanceof Player)) index++;
        }
        return lunar ? new Vec3(index==0?-.68:.68,.75,.48) : new Vec3(index==0?-.8:.8,.33,.83);
    }

    public static boolean board(ServerPlayer pilot, Entity worker, boolean execute) {
        if (!(worker instanceof Villager villager) || !worker.isAlive() || worker.level()!=pilot.level() || villager.isLeashed()) return false;
        Entity ship = pilot.getVehicle();
        UUID owner = pilot.getUUID();
        if (ship == null) return false;
        if (worker.getVehicle()==ship) return crew(worker,owner);
        if (ship instanceof HvRocketEntity carrier) {
            if (!owner.equals(carrier.owner()) || !carrier.boardingOpen() || !carrier.habitableCabin()
                    || worker.isPassenger() || Math.hypot(worker.getX()-carrier.getX(),worker.getZ()-carrier.getZ())>16
                    || Math.abs(worker.getY()-carrier.getY())>90) return false;
        } else if (ship instanceof LunarCraftEntity lander) {
            if (!owner.equals(lander.owner()) || !lander.habitableCabin()) return false;
            if (worker.getVehicle() instanceof HvRocketEntity source) {
                if (lander.phase()!=LunarCraftEntity.Phase.DOCKED || !source.docked() || !crew(worker,owner)
                        || !Objects.equals(source.stationId(),lander.stationId()) || !source.habitableCabin()) return false;
            } else if (worker.isPassenger() || lander.phase()!=LunarCraftEntity.Phase.LANDED || worker.distanceToSqr(ship)>144) return false;
        } else return false;
        if (ship.getPassengers().stream().filter(r -> !(r instanceof Player)).count()>=2) return false;
        if (!execute) return true;
        worker.getPersistentData().putUUID(TICKET,owner);
        return relocate(worker,ship);
    }

    private static boolean relocate(Entity rider, Entity ship) {
        var previous = rider.getVehicle();
        if (previous == ship) return true;
        if (previous != null) SpaceTransit.authorized(rider::stopRiding);
        if (rider.startRiding(ship,true)) {
            rider.fallDistance=0;
            ship.positionRider(rider);
            return true;
        }
        if (previous != null) rider.startRiding(previous,true);
        else rider.getPersistentData().remove(TICKET);
        return false;
    }

    public static void follow(Entity from, Entity to, UUID captain) {
        for (var rider : List.copyOf(from.getPassengers()))
            if (free(to,rider,captain)) relocate(rider,to);
    }

    public static boolean returnToSeat(Entity hand, Entity ship, UUID captain) {
        return ship instanceof LunarCraftEntity lander && lander.phase()==LunarCraftEntity.Phase.LANDED
                && captain.equals(lander.owner()) && lander.habitableCabin() && hand.distanceToSqr(ship)<144
                && free(ship,hand,captain) && relocate(hand,ship);
    }
}
