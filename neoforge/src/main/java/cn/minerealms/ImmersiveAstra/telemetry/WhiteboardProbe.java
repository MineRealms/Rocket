package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.board.shared.Readings;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import java.util.function.Predicate;

/** Read access only. Never call the dashboard's maintenance or action handlers here. */
public final class WhiteboardProbe {
    public static Predicate<UUID> allowed(TelemetryAssets ledger, TelemetryCenterMachine machine, UUID author, UUID reader) {
        var center = ledger.at(machine.address());
        if (!TelemetryAssets.mayView(center,author) || !TelemetryAssets.mayView(center,reader)) return null;
        return id -> id != null && (center.owner.equals(id) || center.team && TelemetryTeams.sameTeam(id,center.owner));
    }

    record Probe(UUID id, double irradiance) {
        Component label() {
            return Component.translatable("immersiveastra.shipyard.hull.probe")
                    .append(" · " + id.toString().substring(0, 8));
        }
    }

    static List<Probe> activeProbes(MinecraftServer server, Predicate<UUID> allowed) {
        return OrbitalVessels.inService(server.overworld()).stream()
                .filter(ship -> ship.hull() == OrbitalShipyardTier.Hull.PROBE && allowed.test(ship.owner()))
                .sorted(Comparator.comparing(OrbitalVessels.Vessel::id))
                .map(ship -> {
                    var view = cn.minerealms.ImmersiveAstra.platform.neo.CelestialService.orbitalView(
                            ship.body(), ship.body(), 0);
                    return view == null ? null : new Probe(ship.id(),
                            view.light().irradiance() * view.light().visibleFraction());
                }).filter(Objects::nonNull).toList();
    }

    public static void collect(Readings out, ServerPlayer player, TelemetryAssets ledger,
                               TelemetryCenterMachine machine, Predicate<UUID> allowed) {
        var server = player.server;
        for (var probe : activeProbes(server, allowed))
            out.add("probe_irradiance:" + probe.id(), probe.label().getString(), probe.irradiance());
        for (var flight : FreightData.get(server).freighterProgress(server, allowed)) {
            out.add("freighter_eta:" + flight.route(), flight.name(), flight.seconds());
            out.add("freighter_signed:" + flight.route(), flight.name(), flight.signed());
        }
        for (var station : cn.minerealms.ImmersiveAstra.station.StationSystems.all(server)) {
            if (station.sealed || !allowed.test(station.owner)) continue;
            for(String key:java.util.List.of("yard_active","yard_done","yard_total","yard_missing"))
                if(out.wants(key+":"+station.id))out.add(key+":"+station.id,station.label(),station.constructionMetric(key));
            out.add("eu:"+station.id,station.label(),station.energy());
            out.add("oxygen:"+station.id,station.label(),station.getFluidInTank(0).getAmount());
            out.add("ready:"+station.id,station.label(),station.operational() ? 1 : 0);
        }
        for (var level : server.getAllLevels()) {
            java.util.List<cn.minerealms.ImmersiveAstra.hv.FlightRocket> ships = new java.util.ArrayList<>(level.getEntities(cn.minerealms.ImmersiveAstra.Astra.ROCKET.get(),
                    ship -> allowed.test(ship.owner())));
            ships.addAll(level.getEntities(cn.minerealms.ImmersiveAstra.rocket.HeavySystems.ROCKET.get(),
                    ship -> allowed.test(ship.owner())));
            for (var ship : ships) {
                var flight = ship.telemetry();
                if (flight == null || ship.missionId() == null) continue;
                String name = ship.getName().getString()+" "+ship.missionId().toString().substring(0,6);
                out.add("alt:"+ship.missionId(),name,flight.altitude());
                out.add("time:"+ship.missionId(),name,flight.elapsed());
            }
        }
    }
}
