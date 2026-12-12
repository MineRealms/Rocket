package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

import java.util.UUID;

/** Exercises the normal crew, cargo, boarding and dimension transfer paths in the station fixture. */
final class StationFlightAccessVerification {
    private StationFlightAccessVerification() {}

    static void verify(ServerLevel host, StationData.Station station) {
        var ground = host.getServer().overworld();
        var data = StationData.get(host.getServer());
        var pilot = new FakePlayer(ground, new GameProfile(UUID.randomUUID(), "AstraPilot"));
        var guest = new FakePlayer(ground, new GameProfile(UUID.randomUUID(), "AstraPassenger"));
        var ship = craft(ground, pilot.getUUID(), ground.getSharedSpawnPos().above(8));
        HvRocketEntity moved = null;
        try {
            require(data.setRole(station, station.owner, pilot.getUUID(), StationData.Role.CREW, true), "crew grant");
            require(data.setRole(station, station.owner, guest.getUUID(), StationData.Role.VISITOR, true), "passenger grant");
            require(ship.configureStation(pilot.getUUID(), station.id, HvMissionPurpose.CREW), "shared target");
            require(ground.addFreshEntity(ship), "ground vehicle");
            pilot.setPos(ship.hatchPosition());
            guest.setPos(ship.hatchPosition());
            require(ship.board(pilot) && !ship.board(guest), "guest requires pilot invitation");
            require(ship.invitePassenger(pilot, guest.getUUID()) && ship.board(guest), "guest accepted into second seat");
            require(!ship.crewAction(guest, 2) && ship.crewAction(pilot, 2), "control belongs to pilot");
            require(ship.crewAction(pilot, 2), "pilot secured for transfer");
            moved = (HvRocketEntity) SpaceTransit.move(ship, host, station.berth());
            require(moved != null && pilot.getVehicle() == moved && guest.getVehicle() == moved
                    && moved.getPassengers().size() == 2 && pilot.level() == host && guest.level() == host,
                    "two riders retained on the same C-20 after dimension handoff");
            SpaceTransit.authorized(pilot::stopRiding);
            require(!moved.crewAction(guest, 2), "remaining passenger cannot take the pilot seat");
            pilot.setPos(moved.hatchPosition());
            require(moved.board(pilot) && moved.crewAction(pilot, 2), "returning pilot can control from either rider order");
            SpaceTransit.authorized(moved::ejectPassengers);
            prepareHold(moved, station, host);
            guest.setPos(Vec3.atCenterOf(station.core()));
            require(data.setRole(station, station.owner, guest.getUUID(), StationData.Role.CARGO, true), "cargo grant");
            require(!moved.openFreightHold(guest, true), "visiting pilot's hold remains private");
            var stationShip = craft(host, station.owner, station.core());
            try {
                require(stationShip.configureStation(station.owner, station.id, HvMissionPurpose.CREW), "station owner's target");
                prepareHold(stationShip, station, host);
                require(stationShip.openFreightHold(guest, true), "cargo handler can open station-owned vessel");
                data.setRole(station, station.owner, guest.getUUID(), StationData.Role.CARGO, false);
                require(!stationShip.openFreightHold(guest, true), "revocation prevents cargo access");
            } finally {
                station.undock(stationShip.getUUID());
                stationShip.discard();
            }
        } finally {
            guest.closeContainer();
            if (moved != null) {
                station.undock(moved.getUUID());
                SpaceTransit.authorized(moved::ejectPassengers);
                moved.discard();
            }
            SpaceTransit.authorized(ship::ejectPassengers);
            ship.discard();
            for (var player : new FakePlayer[]{guest, pilot}) {
                var level = player.serverLevel();
                if (level.getEntity(player.getUUID()) == player) level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            }
            data.setRole(station, station.owner, guest.getUUID(), StationData.Role.CARGO, false);
            data.setRole(station, station.owner, guest.getUUID(), StationData.Role.VISITOR, false);
            data.setRole(station, station.owner, pilot.getUUID(), StationData.Role.CREW, false);
        }
    }

    private static HvRocketEntity craft(ServerLevel level, UUID owner, BlockPos position) {
        var ship = HvEntities.ROCKET.get().create(level);
        require(ship != null, "C-20 registered");
        ship.initialize(HvVehicle.C20, owner, position, Vec3.atBottomCenterOf(position), 180);
        return ship;
    }

    private static void prepareHold(HvRocketEntity ship, StationData.Station station, ServerLevel host) {
        var saved = ship.saveWithoutId(new CompoundTag());
        saved.putInt("Docking", 3);
        saved.putLong("MooredAt", host.getGameTime() - 100);
        ship.load(saved);
        station.dock(ship.getUUID(), HvVehicle.C20.payloadMass);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("C-20 sharing: " + message);
    }
}
