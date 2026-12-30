package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.rocket.HeavySystems;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine.*;

/** Immutable snapshots only, never chunk-load remote assets while polling. */
record TelemetryReport(List<Row> rows) {
    record Row(String category, UUID id, Component label, List<Component> values, FlightProcedure procedure) {
        Row(String category, UUID id, Component label, List<Component> values) {
            this(category,id,label,values,FlightProcedure.EMPTY);
        }
        Row(String category, UUID id, Component label, Component... values) {
            this(category, id, label, List.of(values));
        }
    }

    List<Row> group(String category) {
        return rows.stream().filter(row -> row.category.equals(category)).toList();
    }

    static TelemetryReport collect(TelemetryCenterMachine center, TelemetryAssets.Asset access) {
        var server = ((ServerLevel) center.getLevel()).getServer();
        var rows = new ArrayList<Row>();
        var ledger = TelemetryAssets.get(server);
        var core = ledger.registered(access.id);
        if (core != null) {
            var source = EnvironmentTelemetry.source(server, center, core);
            if (source != null) {
                for (var line : EnvironmentTelemetry.summary(source))
                    rows.add(new Row("ground", null, Component.translatable("immersiveastra.telemetry.environment"), line));
            }
        }
        for (var ref : ledger.visible(access.id, access.owner)) {
            if (TelemetryAssets.centerType(ref.type()) || ref.type().getPath().equals("hv_photovoltaic_station")) continue;
            var log = ledger.at(new TelemetryAssets.Address(ref.dimension(), ref.pos()));
            if (log != null && log.lastFlight != null) {
                rows.add(new Row("flight",log.lastFlight,message("recovered"), List.of(
                        message("duration",Math.round(log.lastElapsed)),
                        message("position", ref.dimension().location().toString(),ref.pos().toShortString())),
                        FlightProcedure.heavy("LANDED",true,true,"ready").recovered()));
            }
            var level = server.getLevel(ref.dimension());
            String state = "offline";
            if (level != null && level.hasChunkAt(ref.pos())) {
                if (!level.getBlockState(ref.pos()).is(BuiltInRegistries.BLOCK.get(ref.type()))) state = "removed";
                else if (MetaMachine.getMachine(level, ref.pos()) instanceof MultiblockControllerMachine machine)
                    state = machine.isFormed() ? "online" : "incomplete";
                else state = "online";
            }
            var type = ref.type().getPath();
            String category = type.endsWith("_launch_pad") || type.equals("launch_complex") ? "pad"
                    : type.contains("elevator") ? "lane" : "ground";
            rows.add(new Row(category,ref.id(),BuiltInRegistries.BLOCK.get(ref.type()).getName(),message(state),
                    message("position",ref.dimension().location().toString(),ref.pos().toShortString())));
        }
        for (var level : server.getAllLevels()) {
            List<FlightRocket> rockets = new ArrayList<>(level.getEntities(Astra.ROCKET.get(), ship -> center.allows(ship.owner())));
            rockets.addAll(level.getEntities(HeavySystems.ROCKET.get(), ship -> center.allows(ship.owner())));
            for (var ship : rockets) {
                var flight = ship.telemetry();
                if (flight == null) continue;
                rows.add(new Row("flight", ship.missionId(), message("rocket", ship.getName(), Component.translatable(
                        "immersiveastra.lunar.flight.phase." + flight.phase().name().toLowerCase(java.util.Locale.ROOT))),List.of(
                        message("flight", Math.round(flight.elapsed()), Math.round(flight.altitude())),
                        message("velocity", Math.round(flight.radialSpeed()), Math.round(flight.tangentSpeed())),
                        message("fuel", Math.round(flight.propellant1()), Math.round(flight.propellant2())),
                        message("energy", Math.round(flight.energyUsed())),
                        message("position", level.dimension().location().toString(), ship.blockPosition().toShortString())),FlightProcedure.live(ship,flight)));
            }
            for (var site : loaded(level)) {
                if (!site.solar || !site.isFormed() || !center.allows(site.getOwnerUUID())) continue;
                var lines = new ArrayList<Component>();
                site.addDisplayText(lines);
                rows.add(new Row("ground", null, message("position", level.dimension().location().toString(),
                        site.getPos().toShortString()), List.copyOf(lines)));
            }
        }
        ledger.appendHistory(center,rows);
        var space = server.getLevel(SpaceRuntime.host());
        if (space != null) for (var station : StationSystems.all(server)) {
            if (station.sealed || !center.allows(station.owner)) continue;
            rows.add(new Row("station", station.id, message("station", station.label()),
                    message(station.operational() ? "online" : "offline"),
                    message("reserve", station.energy(), station.getFluidInTank(0).getAmount())));
            if (cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.paired(server,station)) {
                rows.add(new Row("lane",station.id,message("lane",station.label()),
                        message(cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.finished(server,station)
                                ? "online" : "incomplete")));
            }
        }
        for (var lift : cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.freightSites(server, center::allows)) {
            if (!lift.independent()) continue;
            rows.add(new Row("lane", lift.id(), Component.literal(lift.label()),
                    message(cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.freightSnapshot(server, lift)
                            ? "online" : "incomplete")));
        }
        for (var sat : TelemetrySatellites.readings(server, center::allows)) {
            rows.add(new Row("satellite", sat.id(), Component.literal(sat.label()),
                    message(sat.status().equals("active") ? "online" : sat.status()),
                    sat.signals() == null ? message("range", sat.range()) : Component.translatable("immersiveastra.l10.signal_count", sat.signals())));
        }
        for (var probe : WhiteboardProbe.activeProbes(server, center::allows))
            rows.add(new Row("satellite", probe.id(), probe.label(), Component.translatable(
                    "immersiveastra.telemetry.probe_irradiance", Math.round(probe.irradiance()))));
        for (var habitat : Habitats.installations(server, center::allows)) {
            var climate = habitat.climate();
            rows.add(new Row("habitat", null, habitat.name(), message("climate", climate.temperature(), climate.pressure()),
                    message(climate.breathable() ? "breathable" : "unbreathable"),
                    message("position", habitat.dimension().toString(), habitat.pos().toShortString())));
        }
        for (var freight : TelemetrySystems.freight.read(server, center::allows, access.owner)) {
            rows.add(new Row("freight", null, Component.literal(freight.name()),
                    Component.translatable("immersiveastra.freight.telemetry",
                            Component.translatable("immersiveastra.freight.state." + freight.status()),
                            freight.pending(), freight.delivered())));
        }
        return new TelemetryReport(List.copyOf(rows));
    }
}
