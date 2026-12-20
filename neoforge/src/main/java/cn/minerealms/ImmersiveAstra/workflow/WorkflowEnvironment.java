package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.core.registries.BuiltInRegistries;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class WorkflowEnvironment {
    record Asset(String kind, String name, UUID id, Object value) {
        CompoundTag view() {
            var result = new CompoundTag();
            result.putString("Kind", kind);
            result.putString("Title", name);
            result.putString("Id", id.toString());
            return result;
        }
    }

    record Result(boolean accepted, String reason, UUID flight) {}

    final MinecraftServer server;
    final UUID center;
    final UUID actor;
    final boolean online;
    final Map<UUID, Asset> assets = new LinkedHashMap<>();
    private final EnumSet<WorkflowFacilities.Kind> modules;
    private final FreightData freight;

    WorkflowEnvironment(MinecraftServer server, UUID center, UUID actor) {
        this.server = server;
        this.center = center;
        this.actor = actor;
        this.freight = FreightData.get(server);
        var ledger = TelemetryAssets.get(server);
        var core = ledger.registered(center);
        var level = core == null ? null : server.getLevel(core.dimension());
        var machine = machine(core);
        online = machine instanceof TelemetryCenterMachine telemetry && telemetry.isFormed() && telemetry.powered()
                && ledger.canView(center, actor);
        modules = level == null ? EnumSet.noneOf(WorkflowFacilities.Kind.class) : WorkflowExtension.online(level, center);
        if (!ledger.canView(center, actor)) return;

        for (var ref : ledger.visible(center, actor)) {
            if (isPad(ref)) {
                var block = BuiltInRegistries.BLOCK.get(ref.type());
                add("pad", (block == null ? ref.type().getPath() : block.getName().getString()) + " · "
                        + ref.pos().toShortString(), ref.id(), ref);
            }
        }

        int tier = machine instanceof TelemetryCenterMachine telemetry ? telemetry.workflowTier() : GTValues.EV;
        for (var station : StationSystems.all(server)) {
            if (!ledger.shares(center, station.owner) && !station.canAccessCargo(actor)) continue;
            if (station.sealed || station.anchor() == null) continue;
            add("station", station.label(), station.id, station);
            // A connected 1.21 station provides two different workflow assets.
            if (tier >= GTValues.IV && ElevatorRoutes.paired(server, station)) {
                UUID elevatorId = UUID.nameUUIDFromBytes(("elevator:" + station.id)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                add("elevator", station.label(), elevatorId, station);
            }
        }

        if (tier >= GTValues.IV) {
            for (var lift : ElevatorRoutes.freightSites(server, actor::equals)) add("elevator", lift.label(), lift.id(), lift);
        }

        for (var satellite : cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.readings(server,
                owner -> ledger.shares(center, owner))) {
            add("satellite", satellite.label(), satellite.id(), satellite);
        }
        for (var route : freight.displayViews(server, owner -> ledger.shares(center, owner), actor)) {
            if (freight.workflowRouteAccess(center, route.id())) add("route", route.name(), route.id(), route);
        }
        for (var bus : freight.workflowBuses(center)) {
            if (!bus.present()) continue;
            var pos = bus.address().pos();
            var name = net.minecraft.network.chat.Component.translatable("immersiveastra.workflow.bus."
                    + (!bus.industrial().isEmpty() ? bus.industrial()
                            : (bus.sealed() ? "sealed_" : "public_") + (bus.sending() ? "send" : "receive"))).getString();
            add("bus", name + " · " + bus.address().dimension().location() + " " + pos.toShortString(), bus.workflowId(), bus);
        }
        if (level != null) {
            var network = SignalLinks.get(server).reachable(level, core);
            for (var entry : WorkflowStore.get(server).endpoints(center).entrySet()) {
                if (!network.contains(entry.getKey())) continue;
                var pos = net.minecraft.core.BlockPos.of(entry.getValue().getLong("Pos"));
                var endpoint = SignalEndpoint.at(level, pos, entry.getKey());
                if (endpoint instanceof WorkflowSignalPort.Port port && !port.relay()) {
                    add("signal", (port.outputMode() ? "OUT" : "IN") + " · " + pos.toShortString(), port.id(), port);
                } else if (endpoint instanceof SignalPipeCover cover) {
                    String title = net.minecraft.network.chat.Component.translatable(cover.actuator()
                            ? "item.immersiveastra.pipe_signal_gate" : "item.immersiveastra.pipe_signal_meter").getString();
                    add(cover.actuator() ? "gate" : "pipe", title + " · " + pos.toShortString()
                            + " / " + cover.attachedSide.getName(), cover.id(), cover);
                }
            }
        }
    }

    private void add(String kind, String name, UUID id, Object value) {
        assets.put(id, new Asset(kind, name, id, value));
    }

    private static boolean isPad(TelemetryAssets.Registered ref) {
        var path = ref.type().getPath();
        return path.equals("launch_complex") || path.endsWith("_launch_pad");
    }

    private MetaMachine machine(TelemetryAssets.Registered ref) {
        if (ref == null) return null;
        var world = server.getLevel(ref.dimension());
        if (world == null || !world.hasChunkAt(ref.pos())
                || !ref.type().equals(BuiltInRegistries.BLOCK.getKey(world.getBlockState(ref.pos()).getBlock()))) return null;
        return MetaMachine.getMachine(world, ref.pos());
    }

    private MetaMachine machine(String target) {
        var asset = asset(target);
        return asset != null && asset.value instanceof TelemetryAssets.Registered address ? machine(address) : null;
    }

    Asset asset(String id) {
        UUID key = uuid(id);
        return key == null ? null : assets.get(key);
    }

    static UUID uuid(String id) {
        if (id == null || id.length() != 36) return null;
        try { return UUID.fromString(id); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    boolean available(WorkflowNodes.Spec spec) {
        if (spec.id().equals("cargo_handoff")) return false;
        boolean enabled = spec.capability().isEmpty()
                || modules.stream().anyMatch(kind -> kind.id.equals(spec.capability()));
        return enabled && (spec.assetKind().isEmpty()
                || assets.values().stream().anyMatch(asset -> matchesKind(spec.assetKind(), asset.kind)));
    }

    String lock(WorkflowGraph.Node node) { return lock(node, null); }

    String lock(WorkflowGraph.Node node, WorkflowGraph graph) {
        var spec = WorkflowNodes.find(node.type());
        if (spec == null) return "unknown_node";
        if (node.type().equals("cargo_handoff")) return "physical_transport_required";
        if (!spec.capability().isEmpty() && modules.stream().noneMatch(kind -> kind.id.equals(spec.capability()))) {
            return "missing_" + spec.capability();
        }
        if (!available(spec)) return "asset_unavailable";
        for (var field : spec.parameters().entrySet()) {
            String name = field.getKey(), kind = field.getValue();
            if (graph != null && graph.input(node.id(), name) != null) continue;
            if (!java.util.Set.of("asset", "station", "location", "pad", "route", "signal", "elevator", "bus", "pipe", "gate").contains(kind)) continue;
            String value = node.text(name, "");
            var asset = asset(value);
            if (!value.isEmpty() && (asset == null || !matchesKind(kind, asset.kind))) {
                return "asset_unavailable";
            }
        }
        return null;
    }

    static boolean matchesKind(String expected, String actual) {
        return expected.equals(actual) || expected.equals("asset") || expected.equals("pipe") && actual.equals("gate")
                || expected.equals("location") && (actual.equals("station") || actual.equals("elevator"));
    }

    private FlightRocket current(String id) {
        if (machine(id) instanceof LaunchComplexMachine pad) {
            var ship = pad.craft();
            if (ship != null) return ship;
        }
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        var latest = WorkflowFlights.get(server).latest(ref);
        if (latest != null) {
            for (var level : server.getAllLevels()) {
                if (level.getEntity(latest) instanceof FlightRocket ship && !ship.isRemoved()
                        && ref.owner().equals(ship.owner())) return ship;
            }
        }
        return null;
    }

    Boolean ready(String id) {
        if (machine(id) instanceof LaunchComplexMachine pad) {
            var ship = pad.craft();
            return pad.isFormed() && !pad.busy() && ship != null && ship.loaded() && ship.staged();
        }
        var asset = asset(id);
        var ship = current(id);
        if (ship == null || asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        var level = server.getLevel(ref.dimension());
        return level != null && ship.atPad(ref.pos())
                && cn.minerealms.ImmersiveAstra.ground.GroundSystems.ready(level, ref.pos(), ship.vehicle());
    }

    UUID ship(String id) {
        var ship = current(id);
        if (ship != null) return ship.missionId();
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        return WorkflowFlights.get(server).latest(ref);
    }

    String status(String id) {
        var ship = current(id);
        if (ship != null && !ship.staged()) return ship.phase().name().toLowerCase(Locale.ROOT);
        if (machine(id) instanceof LaunchComplexMachine pad) return pad.status();
        if (ship != null) return "pad";
        var asset = asset(id);
        if (asset != null && asset.value instanceof FreightData.View route) return route.status();
        if (asset != null && asset.value instanceof StationService station) return station.ready() ? "ready" : "offline";
        if (asset != null && asset.value instanceof cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.Reading satellite) return satellite.status();
        return null;
    }

    Long stock(String id, String item) {
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof StationService station)) return null;
        if (station.canAccessCargo(actor)) keep(station);
        return freight.workflowStock(server, station, actor, item);
    }

    Long busStock(String id, String item) {
        var asset = asset(id);
        return asset != null && asset.value instanceof FreightData.BusView bus
                ? freight.workflowBusStock(center, bus.id(), item) : null;
    }

    Long metric(String id, String metric) {
        var asset = asset(id);
        if (asset == null) return null;
        if (asset.value instanceof StationService station) {
            return switch (metric) {
                case "oxygen" -> (long) station.oxygen();
                case "energy" -> (long) station.energy();
                case "fuel" -> (long) station.fuel();
                case "docked" -> station.docked() ? 1L : 0L;
                default -> null;
            };
        }
        if (asset.value instanceof cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.Reading satellite) {
            return switch (metric) {
                case "range" -> (long) satellite.range();
                case "signals" -> satellite.signals();
                default -> null;
            };
        }
        if (asset.value instanceof FreightData.View route) {
            return switch (metric) {
                case "in_transit" -> (long) route.pending();
                case "delivered" -> route.delivered();
                case "trips" -> route.trips();
                default -> null;
            };
        }
        var ship = current(id);
        var computer = ship == null ? null : ship.telemetry();
        if (computer != null) {
            if (ship instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity rocket && rocket.staged()) {
                return switch (metric) {
                    case "oxygen" -> (long) rocket.loadedOxidizer();
                    case "fuel" -> (long) rocket.loadedFuel();
                    case "energy" -> rocket.loadedEnergy();
                    case "ready" -> Boolean.TRUE.equals(ready(id)) ? 1L : 0L;
                    case "altitude" -> 0L;
                    default -> null;
                };
            }
            var engine = ship.propulsion();
            var type = ship.vehicle();
            // The launch complex carries a different propellant load from the C-20 flight model.
            boolean heavy = ship instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
            int oxygen = heavy ? 16_000 : engine.oxygenMb(type);
            int fuel = heavy ? 10_000 : engine.fuelMb(type);
            long battery = heavy ? 2_000_000 : type.batteryEu;
            double mass = heavy ? fuel * .8 + oxygen * 1.14 : engine.propellantMass(type);
            var fraction = Math.clamp(1.0 - computer.usedPropellant() / mass, 0.0, 1.0);
            return switch (metric) {
                case "oxygen" -> Math.round(oxygen * fraction);
                case "fuel" -> Math.round(fuel * fraction);
                case "energy" -> Math.max(0L, battery - Math.round(computer.energyUsed()));
                case "altitude" -> (long) computer.altitude();
                case "ready" -> Boolean.TRUE.equals(ready(id)) ? 1L : 0L;
                default -> null;
            };
        }
        return null;
    }

    Boolean reached(String pad, UUID ship, String phase) {
        if (ship == null) return null;
        var asset = asset(pad);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        if (ref.type().getPath().equals("launch_complex") && phase.equals("recovered")
                && TelemetryAssets.get(server).heavyWasRecovered(ref, ship)) return true;
        var result = WorkflowFlights.get(server).reached(ref, ship, phase, freight, server);
        if (result != null) return result;
        var current = current(pad);
        return current != null && ship.equals(current.missionId()) ? Boolean.FALSE : null;
    }

    Result command(String type, String id, String target, UUID request) {
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)
                || !actor.equals(ref.owner()) || !(machine(id) instanceof LaunchComplexMachine pad)) {
            return new Result(false, "unsupported_flight", null);
        }
        var destination = asset(target);
        StationService station = destination != null && destination.value instanceof StationService found ? found : null;
        if (target != null && !target.isBlank() && (station == null || !station.canAccessCargo(actor)))
            return new Result(false, "asset_unavailable", null);
        var ship = pad.craft();
        if (pad.superHeavy()) {
            boolean accepted = type.equals("launch") ? station != null && destination.kind.equals("station")
                    && pad.requestStationSupply(actor, station.id)
                    : pad.action(type.equals("fuel") ? "load" : type, actor);
            if (ship == null && accepted) ship = pad.craft();
            return new Result(accepted, accepted ? "accepted" : pad.status(), ship == null ? null : ship.missionId());
        }
        if (type.equals("assemble") && ship == null && station != null)
            ship = pad.assembleFreight(actor, station.id);
        if (station != null && (ship == null || !station.id.equals(ship.stationId())))
            return new Result(false, "target_or_crew", null);
        boolean accepted = type.equals("assemble") && ship != null
                ? ship.staged() && actor.equals(ship.owner())
                : pad.action(type.equals("fuel") ? "load" : type, actor);
        if (ship == null && accepted) ship = pad.craft();
        return new Result(accepted, accepted ? "accepted" : pad.status(), ship == null ? null : ship.missionId());
    }

    boolean route(String id, Boolean enabled, Integer target) {
        var asset = asset(id);
        return asset != null && asset.value instanceof FreightData.View
                && freight.workflowRoute(asset.id, actor, enabled, target);
    }

    Boolean shuttleClear(String route) {
        var asset = asset(route);
        return asset != null && asset.value instanceof FreightData.View ? freight.shuttleClear(server, asset.id, actor) : null;
    }

    boolean requestFreight(String route, UUID operation, int amount, long timeout) {
        var asset = asset(route);
        return asset != null && asset.value instanceof FreightData.View
                && freight.requestShipment(server, asset.id, actor, operation, amount, timeout);
    }

    void cancelShipment(UUID id) {
        if (id != null) freight.cancelShipment(server, id, actor);
    }

    FreightData.ShipmentView shipment(UUID id) {
        return id == null ? null : freight.shipment(id, actor);
    }

    private void keep(StationService station) {
        var space = server.getLevel(SpaceRuntime.host());
        if (space != null) station.keepForWorkflow(space);
    }

    void keepStation(String id) {
        var asset = asset(id);
        if (asset != null && asset.value instanceof StationService station
                && asset.kind.equals("station") && station.canAccessCargo(actor)) {
            keep(station);
        }
    }

    boolean assignCarrier(String route, String pad, boolean include) {
        var destination = asset(route);
        var candidate = asset(pad);
        return destination != null && destination.value instanceof FreightData.View
                && candidate != null && candidate.value instanceof TelemetryAssets.Registered ref
                && freight.workflowCarrier(server, destination.id, actor, ref.dimension(), ref.pos(), include);
    }

    boolean elevator(String id, String route) {
        var asset = asset(id);
        if (asset == null || !asset.kind.equals("elevator")) return false;
        if (asset.value instanceof ElevatorRoutes.FreightSite lift) return freight.workflowElevator(uuid(route), actor, lift);
        return asset.value instanceof StationService station && freight.workflowElevator(uuid(route), actor, station);
    }

    Long elevatorProgress(String id) {
        var asset = asset(id);
        if (asset == null || !asset.kind.equals("elevator")) return null;
        if (asset.value instanceof ElevatorRoutes.FreightSite lift) return Math.round(100 * ElevatorRoutes.freightProgress(server, lift));
        return asset.value instanceof StationService station ? Math.round(100 * ElevatorRoutes.progress(server, station)) : null;
    }

    Long pipeMetric(String id, String metric, String material) {
        var cover = pipeCover(id);
        return cover == null ? null : cover.sample(SignalPipeCover.Metric.parse(metric), material);
    }

    boolean gate(String id, boolean open) {
        var cover = pipeCover(id);
        return cover != null && cover.setGate(open);
    }

    boolean switchGate(String first, String second, boolean selectSecond) {
        var a = pipeCover(first);
        var b = pipeCover(second);
        if (a == null || b == null || a == b || !a.actuator() || !b.actuator()) return false;
        var close = selectSecond ? a : b;
        var open = selectSecond ? b : a;
        return close.setGate(false) && open.setGate(true);
    }

    private SignalPipeCover pipeCover(String id) {
        var asset = asset(id);
        if (!online || !modules.contains(WorkflowFacilities.Kind.SIGNALS)
                || asset == null || !(asset.value instanceof SignalPipeCover cover)) return null;
        var core = TelemetryAssets.get(server).registered(center);
        if (core == null) return null;
        var level = server.getLevel(core.dimension());
        return level != null && cover.registered(level, core)
                && SignalEndpoint.at(level, cover.position(), cover.id()) == cover
                && SignalLinks.get(server).reachable(level, core).contains(cover.id()) ? cover : null;
    }

    Integer signal(String id) {
        var asset = asset(id);
        return online && asset != null && asset.value instanceof WorkflowSignalPort.Port port && port.connected()
                ? port.sample() : null;
    }

    boolean emit(String id, UUID request, int value, int ticks) {
        var asset = asset(id);
        return online && modules.contains(WorkflowFacilities.Kind.SIGNALS)
                && asset != null && asset.value instanceof WorkflowSignalPort.Port port && port.emit(request, value, ticks);
    }
}
