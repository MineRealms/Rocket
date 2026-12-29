package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.platform.forge.CelestialService;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

final class InterplanetaryFreight {
    static final int LOADING_TICKS = 100;
    static final int UNLOAD_WAIT = 2400;

    record Endpoint(String body, UUID station) {
        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("Body", body);
            if (station != null) tag.putUUID("Station", station);
            return tag;
        }

        static Endpoint read(CompoundTag tag) {
            return new Endpoint(tag.getString("Body"), tag.hasUUID("Station") ? tag.getUUID("Station") : null);
        }
    }

    record RoutePlan(UUID ship, UUID home, Endpoint source, Endpoint target) {
        boolean startsAtHome() { return home.equals(source.station()); }

        boolean startsAtHome(String vesselBody) {
            if (home.equals(source.station())) return true;
            if (source.station() != null || vesselBody == null) return false;
            String body = registeredBody(vesselBody);
            return body.equals(source.body());
        }

        long travelTicks(MinecraftServer server) {
            if(CelestialService.freightTransferTicks(source.body(),target.body())<=0)return 0;
            return TransitPlan.duration(source.body(),target.body(),OrbitalVessels.drive(server.overworld(),ship));
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("Ship", ship);
            tag.putUUID("Home", home);
            tag.put("Source", source.save());
            tag.put("Target", target.save());
            return tag;
        }

        static RoutePlan read(CompoundTag tag) {
            if (!tag.hasUUID("Ship") || !tag.hasUUID("Home")) return null;
            return new RoutePlan(tag.getUUID("Ship"), tag.getUUID("Home"),
                    Endpoint.read(tag.getCompound("Source")), Endpoint.read(tag.getCompound("Target")));
        }
    }

    enum Stage { LOADING, POSITIONING, LOADING_REMOTE, OUTBOUND, UNLOADING, RETURNING, REFUND, RECOVERING }

    static final class Flight {
        final long travel;
        final int loaded;
        Stage stage = Stage.LOADING;
        long due;
        int signed;
        boolean carried;
        // Legacy flights removed source stock when the order was created.
        boolean withdrawn;

        Flight(long travel, int loaded, long due) {
            this.travel = travel;
            this.loaded = loaded;
            this.due = due;
        }

        long seconds(long now) {
            return stage == Stage.UNLOADING || stage == Stage.REFUND ? 0 : Math.max(0, due - now + 19) / 20;
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("Stage", stage.name());
            tag.putLong("Travel", travel);
            tag.putLong("Due", due);
            tag.putInt("Loaded", loaded);
            tag.putInt("Signed", signed);
            tag.putBoolean("Carried", carried);
            tag.putBoolean("Withdrawn", withdrawn);
            return tag;
        }

        static Flight read(CompoundTag tag) {
            var flight = new Flight(Math.max(1, tag.getLong("Travel")), tag.getInt("Loaded"), tag.getLong("Due"));
            try { flight.stage = Stage.valueOf(tag.getString("Stage")); }
            catch (IllegalArgumentException invalid) { flight.stage = Stage.REFUND; }
            flight.signed = tag.getInt("Signed");
            flight.carried = tag.getBoolean("Carried");
            flight.withdrawn = !tag.contains("Withdrawn") || tag.getBoolean("Withdrawn");
            return flight;
        }
    }

    static boolean eligible(OrbitalVessels.Vessel vessel, UUID actor) {
        return vessel != null && vessel.owner().equals(actor)
                && vessel.hull() == OrbitalShipyardTier.Hull.FREIGHTER
                && vessel.phase() == OrbitalVessels.Phase.IN_SERVICE;
    }

    // The ship's registered home may be distinct from both cargo endpoints.
    static boolean homeAuthorized(MinecraftServer server, OrbitalVessels.Vessel vessel, UUID actor) {
        var home = OrbitalFreight.byId(server, vessel.station());
        if (home == null || home.lift() || !home.canAccessCargo(actor) || vessel.body() == null) return false;
        var station = home.station();
        return station.canVisit() && station.orbiting(station.body)
                && registeredBody(vessel.body()).equals(registeredBody(station.body))
                && vessel.dimension().equals(cn.minerealms.ImmersiveAstra.station.StationService.host(server).location())
                && station.contains(vessel.anchor().getX(), vessel.anchor().getZ());
    }

    private static String registeredBody(String body) {
        return body.startsWith("immersiveastra:") ? body : "immersiveastra:" + body;
    }

    static boolean homeBodyMatches(String vesselBody, Endpoint source, Endpoint target) {
        if (vesselBody == null || source == null || target == null) return false;
        String home = registeredBody(vesselBody);
        return home.equals(source.body()) || home.equals(target.body());
    }

    static Endpoint endpoint(MinecraftServer server, FreightAddress address, UUID actor) {
        var orbital = OrbitalFreight.at(server, address);
        if (orbital != null) {
            var station = orbital.station();
            if (!orbital.canAccessCargo(actor) || station == null || !station.canVisit()
                    || !station.orbiting(station.body)) return null;
            return new Endpoint("immersiveastra:" + station.body, orbital.id());
        }
        if (address.level(server) == null) return null;
        var profile = cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment.profile(address.dimension().location().toString());
        if (profile != null && !profile.orbital()) return new Endpoint("immersiveastra:" + profile.body(), null);
        var binding = IntegrationService.serverCatalog().binding(address.dimension());
        return binding != null && binding.surface() ? new Endpoint(binding.body().id().toString(), null) : null;
    }

    static int capacity(boolean fluid) { return fluid ? FreightPort.TANK : FreightPort.SLOTS * 64; }

    static boolean payDeparture(MinecraftServer server, RoutePlan plan, long travel) {
        var endpoint = OrbitalFreight.byId(server, plan.home());
        if (endpoint == null || endpoint.lift()) return false;
        var ledger=server.overworld();
        int tier=OrbitalVessels.drive(ledger,plan.ship());
        int cost=TransitPlan.charge(tier,plan.source().body(),plan.target().body(),ledger.getGameTime(),true);
        if(OrbitalVessels.bank(ledger,plan.ship())<cost)return false;
        int fuel = 800 + (int) (travel / 16);
        int oxidizer = fuel * 18 / 10;
        int eu = 160_000 + (int) travel * 20;
        var station = endpoint.station();
        if (!station.canVisit() || station.energy < eu + 16_000 || station.fuel < fuel || station.oxidizer < oxidizer)
            return false;
        if(!OrbitalVessels.debit(ledger,plan.ship(),cost))return false;
        station.energy -= eu;
        station.fuel -= fuel;
        station.oxidizer -= oxidizer;
        cn.minerealms.ImmersiveAstra.station.StationData.get(server).setDirty();
        return true;
    }

    private InterplanetaryFreight() {}
}
