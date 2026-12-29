package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.hv.HvCargo;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

final class OrbitalFreight {
    static final int LOADING = 100, DEPARTURE = 200, CRUISE = 1200, APPROACH = 300, UNLOAD_WAIT = 2400;
    enum Stage { LOADING, OUTBOUND, CRUISE, APPROACH, UNLOADING, LEAVING, RETURN_CRUISE, RETURN_APPROACH, REFUND }

    record Permit(UUID token, UUID source, UUID target, UUID origin, UUID destination, FreightFilter filter, boolean heavy, long sourceEpoch, long targetEpoch) {
        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("Token", token);
            tag.putUUID("Source", source);
            tag.putUUID("Target", target);
            tag.putUUID("Origin", origin);
            tag.putUUID("Destination", destination);
            tag.putString("Material", filter.toString());
            tag.putBoolean("Heavy", heavy);
            tag.putLong("SourceEpoch", sourceEpoch);
            tag.putLong("TargetEpoch", targetEpoch);
            return tag;
        }

        static Permit read(CompoundTag tag) {
            var filter = FreightFilter.parse(tag.getString("Material"));
            if (filter == null || !tag.hasUUID("Token") || !tag.hasUUID("Source") || !tag.hasUUID("Target")
                    || !tag.hasUUID("Origin") || !tag.hasUUID("Destination")) return null;
            return new Permit(tag.getUUID("Token"), tag.getUUID("Source"), tag.getUUID("Target"), tag.getUUID("Origin"),
                    tag.getUUID("Destination"), filter, tag.getBoolean("Heavy"), tag.getLong("SourceEpoch"), tag.getLong("TargetEpoch"));
        }
    }

    static final class Flight {
        final UUID origin, permit;
        final boolean heavy;
        final int initialLoad;
        Stage stage = Stage.LOADING;
        long since;
        int signed;
        Flight(UUID origin, UUID permit, boolean heavy, int initialLoad, long since) {
            this.origin = origin;
            this.permit = permit;
            this.heavy = heavy;
            this.initialLoad = initialLoad;
            this.since = since;
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("Origin", origin);
            tag.putUUID("Permit", permit);
            tag.putBoolean("Heavy", heavy);
            tag.putInt("InitialLoad", initialLoad);
            tag.putString("Stage", stage.name());
            tag.putLong("Since", since);
            tag.putInt("Signed", signed);
            return tag;
        }

        static Flight read(CompoundTag tag) {
            var flight = new Flight(tag.getUUID("Origin"), tag.getUUID("Permit"), tag.getBoolean("Heavy"),
                    tag.getInt("InitialLoad"), tag.getLong("Since"));
            try { flight.stage = Stage.valueOf(tag.getString("Stage")); }
            catch (IllegalArgumentException invalid) { flight.stage = Stage.REFUND; }
            flight.signed = tag.getInt("Signed");
            return flight;
        }
    }

    static int capacity(boolean heavy, boolean liquid) {
        return HvCargo.freightUnits(heavy ? HvVehicle.H40 : HvVehicle.C20, liquid);
    }

    static StationBerths.Port port(boolean heavy) {
        return heavy ? StationBerths.Port.H1 : StationBerths.Port.F1;
    }

    static boolean authorized(MinecraftServer server, Permit permit, FreightPort source, FreightPort target) {
        if (source == null || target == null || !source.present || !target.present || !source.sending || target.sending
                || !source.id.equals(permit.source) || !target.id.equals(permit.target)
                || source.accessEpoch != permit.sourceEpoch || target.accessEpoch != permit.targetEpoch
                || !permit.filter.equals(source.filter)
                || (source.sealed || target.sealed) && (!source.sealed || !target.sealed
                || source.center == null || !source.center.equals(target.center))) return false;
        var origin = at(server, source.address);
        var destination = at(server, target.address);
        return origin != null && destination != null && !origin.id().equals(destination.id())
                && source.address.dimension().equals(target.address.dimension())
                && origin.id().equals(permit.origin) && destination.id().equals(permit.destination)
                && origin.canAccessCargo(source.owner) && destination.canAccessCargo(target.owner)
                && origin.orbitingEarth() && destination.orbitingEarth()
                && origin.accepts(permit.heavy) && destination.accepts(permit.heavy);
    }

    record Endpoint(StationService station, ElevatorRoutes.FreightSite terminal) {
        UUID id() { return lift() ? terminal.id() : station.id; }
        String label() { return lift() ? terminal.label() : station.label(); }
        boolean lift() { return terminal != null; }
        BlockPos anchor() { return lift() ? terminal.anchor() : station.anchor(); }
        BlockPos service() { return lift() ? terminal.orbit() : station.anchor(); }
        boolean orbitingEarth() { return lift() || !station.sealed && station.orbiting("earth"); }
        boolean canAccessCargo(UUID actor) { return lift() ? terminal.owner().equals(actor) : station.canAccessCargo(actor); }
        boolean accepts(boolean heavy) { return !heavy || !lift() || terminal.heavy(); }
        boolean heavyLift() { return lift() && terminal.heavy(); }
    }

    // A full-size generator or GT line can occupy the station claim outside the docking radius.
    static InterplanetaryFreight.Endpoint industrialSite(ServerLevel level, BlockPos pos, UUID actor) {
        var station=StationSystems.claimAt(level,pos);
        if(station==null || !station.ready() || !station.orbiting(station.orbitalBody())
                || !station.canAccessCargo(actor))return null;
        return new InterplanetaryFreight.Endpoint("immersiveastra:"+station.orbitalBody(),station.id);
    }

    static Endpoint at(MinecraftServer server, FreightAddress address) {
        var level = address.level(server);
        if (level == null) return null;
        var lift = ElevatorRoutes.independentFreightSite(level, address.pos());
        if (lift != null) return new Endpoint(null, lift);
        var station = StationSystems.stationAt(level, address.pos());
        return station == null ? null : new Endpoint(station, null);
    }

    static Endpoint byId(MinecraftServer server, UUID id) {
        var lift = ElevatorRoutes.independentFreightSite(server, id);
        if (lift != null) return new Endpoint(null, lift);
        var station = StationSystems.byId(server, id);
        return station == null ? null : new Endpoint(station, null);
    }

    static boolean powered(ServerLevel level, Endpoint endpoint) {
        if (endpoint == null || !endpoint.orbitingEarth()) return false;
        return endpoint.lift() ? ElevatorRoutes.shuttleSupply(level, endpoint.terminal, 0, false)
                : endpoint.station.ready() && endpoint.station.energy() >= 16_000;
    }

    static boolean canDepart(ServerLevel level, Endpoint origin, boolean heavy) {
        int eu = heavy ? 160_000 : 32_000;
        int fuel = heavy ? 1000 : 240;
        if (origin.lift()) return ElevatorRoutes.shuttleSupply(level, origin.terminal, eu * 6L, false);
        return origin.station.canSupplyShuttle(eu, fuel, fuel * 18 / 10);
    }

    static boolean payDeparture(MinecraftServer server, ServerLevel level, Endpoint origin, boolean heavy) {
        int eu = heavy ? 160_000 : 32_000;
        if (origin.lift()) return ElevatorRoutes.shuttleSupply(level, origin.terminal, eu * 6L, true);
        int fuel = heavy ? 1000 : 240;
        int oxidizer = fuel * 18 / 10;
        return origin.station.spendShuttleSupplies(eu, fuel, oxidizer);
    }

    static boolean vertical(Endpoint endpoint, boolean heavy) { return endpoint.lift() || !heavy; }

    static Vec3 dock(Endpoint endpoint, boolean heavy) {
        if (endpoint.lift()) {
            var anchor = endpoint.anchor();
            if (!endpoint.heavyLift()) return Vec3.atBottomCenterOf(anchor.offset(30, 3, -12));
            return Vec3.atBottomCenterOf(heavy ? anchor.offset(124, 26, -32) : anchor.offset(120, 26, 24));
        }
        var station = endpoint.station;
        return heavy ? HeavyCargoBerth.shipPosition(station) : station.berth().add(-20, 0, 0);
    }

    static boolean berthReady(ServerLevel level, Endpoint endpoint, boolean heavy) {
        if (level == null || endpoint == null || !endpoint.orbitingEarth() || !endpoint.accepts(heavy)
                || !level.hasChunkAt(BlockPos.containing(dock(endpoint, heavy)))) return false;
        if (heavy && !endpoint.lift() && !HeavyCargoBerth.ready(level, endpoint.station)) return false;
        var contact = dock(endpoint, heavy);
        AABB corridor;
        if (vertical(endpoint, heavy)) {
            double radius = heavy ? 3.2 : 1.65;
            corridor = new AABB(contact.x - (heavy ? 5.3 : 3), contact.y + .1, contact.z - radius,
                    contact.x + (heavy ? 4.1 : 2.3), contact.y + (heavy ? 22 : 20), contact.z + radius);
        } else {
            corridor = new AABB(contact.x - 24, contact.y + .1, contact.z - 3.2, contact.x + 4.1, contact.y + 5.5, contact.z + 3.2);
        }
        return level.getWorldBorder().isWithinBounds(corridor) && level.noCollision(corridor) && !level.containsAnyLiquid(corridor);
    }

    private OrbitalFreight() {}
}
